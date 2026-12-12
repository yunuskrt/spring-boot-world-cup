# Phase 06 — Tournament Lifecycle

## Status

Complete

## Goals

All five Open Questions below were decided as recommended on 2026-12-12, so the Goals stand as written.

- **`mysql-db-dump.sql`:** add the `tournaments` table (see [Schema](#schema)).
- **`tournament/TournamentSchedule.java`:** a pure rule class: no Spring, no JPA, no I/O, no `Clock` field. The times come in as arguments.
  - `START = LocalTime.MIDNIGHT` and `END = LocalTime.of(20, 0)` (T1), as constants.
  - `static LocalDate dateOf(Instant instant)`: the UTC date of an instant.
  - `static Instant startOf(LocalDate date)`: that date at 00:00 UTC.
  - `static Instant endOf(LocalDate date)`: that date at 20:00 UTC.
  - `static boolean isOpen(Instant instant)`: true from 00:00:00 UTC inclusive to 20:00:00 UTC exclusive (Open Question 1).
- **`tournament/Tournament.java`:** an entity mapped to `tournaments`: `id`, `date` (`LocalDate`), `startsAt` and `endsAt` (`Instant`). It has getters only, a protected no-arg constructor, and `static Tournament forDate(LocalDate date)`, which takes its times from `TournamentSchedule`.
- **`tournament/TournamentRepository.java`:**
  - `Optional<Tournament> findByDate(LocalDate date)`.
  - `int insertIfAbsent(LocalDate date, Instant startsAt, Instant endsAt)`: a native `@Modifying` query with its own `@Transactional`:

    ```sql
    INSERT INTO tournaments (tournament_date, starts_at, ends_at)
    VALUES (:date, :startsAt, :endsAt)
    ON DUPLICATE KEY UPDATE id = id
    ```

    It creates the row, or does nothing when the date already has one (Open Question 3).
- **`tournament/TournamentInfo.java`:** a record `(long id, LocalDate date, Instant startsAt, Instant endsAt)` with `static from(Tournament)`. Callers get this immutable value, not a detached entity.
- **`tournament/TournamentService.java`:** `Optional<TournamentInfo> currentTournament()`, annotated `@Transactional(propagation = Propagation.NEVER)` (see [Concurrency](#concurrency)):
  1. `now = clock.instant()`. If `!TournamentSchedule.isOpen(now)`, return empty and touch no table (Open Question 5).
  2. `date = TournamentSchedule.dateOf(now)`. Return the row from `findByDate(date)` if there is one.
  3. Otherwise run `insertIfAbsent(date, startOf(date), endOf(date))`, then `findByDate(date)` again. A missing row at that point is an `IllegalStateException` (500): it can't happen.
- **`context/project-overview.md`:**
  - Open Question 13 becomes **Decided**.
  - Open Question 5 records the window boundary decided here. It stays Open: the `TOURNAMENT_NOT_ACTIVE` error is Phase 07.
  - Open Question 11 gains "Tournament rows (Phase 06): insert-if-absent on the unique date".
- **`context/api-contract.md`:** drop the ⚠️ OQ 13 markers from endpoints 3 and 7. The ⚠️ OQ 5 marker on `TOURNAMENT_NOT_ACTIVE` stays until Phase 07.
- **Tests:**
  - `tournament/TournamentScheduleTest.java`, with no mocks:
    - `isOpen` at 00:00:00, at 19:59:59.999999999, at 20:00:00 and at 23:59:59.999999999;
    - `dateOf` just before and just after midnight UTC;
    - `startOf` and `endOf` for an ordinary date, 29 February 2028 and 31 December 2026.
  - `tournament/TournamentServiceTest.java`, with a Mockito repository and a fixed `Clock`:
    - outside the window: empty, and no repository call;
    - the row exists: returned, with no insert;
    - the row is missing: inserted with 00:00 and 20:00 UTC of that date, then read back;
    - at exactly 00:00:00, today's row; at exactly 20:00:00, empty.
  - `tournament/TournamentServiceIT.java`, with Testcontainers MySQL and a pinned `Clock` inside the window:
    - the first call creates one row whose stored `starts_at` and `ends_at` are 00:00 and 20:00 UTC, read raw with `JdbcTemplate`;
    - a second call returns the same id, and there is still one row;
    - **concurrency:** 20 parallel first calls on an empty table leave exactly one row, and all 20 return its id;
    - a call inside a running transaction throws `IllegalTransactionStateException`.

## Schema

```sql
CREATE TABLE IF NOT EXISTS tournaments (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_date DATE        NOT NULL,
    starts_at       DATETIME(6) NOT NULL,
    ends_at         DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tournaments_date (tournament_date),
    CONSTRAINT chk_tournaments_window CHECK (starts_at < ends_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
```

- One row per UTC day (T1). The unique key makes a second row for the same day impossible, and it is also the index for `findByDate`.
- The column is `tournament_date` because `DATE` is a MySQL keyword.
- Times are stored as UTC `DATETIME(6)`. The app already sets `hibernate.jdbc.time_zone=UTC`. `DATETIME` has no 2038 limit and isn't converted by the session time zone, as `TIMESTAMP` is.
- `starts_at` and `ends_at` are stored even though they follow from the date (Open Question 4). Phase 12 can then find ended tournaments with `ends_at <= now`, and each row reads on its own.
- No status or `settled_at` column yet. Phase 12 adds what settlement needs.

## Window

| Instant (UTC) | `isOpen` | `currentTournament()` |
| --- | --- | --- |
| 00:00:00.000 | true | today's row, created on first call |
| 10:15:30 | true | today's row |
| 19:59:59.999999999 | true | today's row |
| 20:00:00.000 | **false** | empty |
| 23:59:59.999999999 | false | empty |

- The window is half-open: [00:00, 20:00) UTC (Open Question 1). Every instant is either open or closed, and none is both.
- This matches what project Open Questions 5 and 8 recommend: entry until just before 20:00, and no score at or after 20:00.
- The next day's tournament starts by itself: at 00:00 the date changes, and the first call that day creates the row (T1).

## Concurrency

The shared state is the one row per UTC day. Many first calls just after midnight must leave exactly one row and agree on its id.

- **Mechanism:**
  1. Read by date. This is the fast path: one lookup on a unique index.
  2. If there's no row, run the insert-if-absent. The unique key decides the race inside MySQL: one insert creates the row; the others find the duplicate and change nothing.
  3. Read by date again.
- **Each step runs in its own short transaction.** This matters in MySQL. Under its default isolation (`REPEATABLE READ`), a transaction keeps seeing the database as it was at its first read. If step 1 and step 3 shared a transaction, step 3 could miss a row that another request committed in between, and get "no row" right after an insert that found a duplicate.
- **`Propagation.NEVER`** makes this hold: calling `currentTournament()` inside a transaction throws. Phase 07 therefore gets the tournament first, then opens its own transaction for the entry.
- **No hot-path lock.** Once today's row exists, every call is one indexed read. No insert takes a lock that all entries would queue behind.
- Under MySQL 8's default auto-increment mode, an insert that hits a duplicate still uses up an id. The losers of a midnight race leave a gap in tournament ids. That is harmless.
- **Proof:** the 20-call test in `TournamentServiceIT`.

## Open Questions

All five were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`, each as recommended.

1. **Window boundaries.** T1 says "00:00 to 20:00 UTC" but not whether 20:00 itself is inside.
   - **Options:**
     - (a) Half-open, [00:00, 20:00): open at exactly 00:00:00, closed at exactly 20:00:00.
     - (b) Closed, [00:00, 20:00]: 20:00:00.000 is still open.
   - **Recommended:** (a). Each instant belongs to exactly one state, and it matches project Open Questions 5 and 8 ("until just before 20:00", "at or after 20:00 no score"). With (b), a level-up at 20:00:00.000 would both count and fall after the end.
   - **Decided: (a).** Half-open, [00:00, 20:00) UTC.
   - **Status:** Decided

2. **How the day's tournament row comes to exist** (project Open Question 13).
   - **Options:**
     - (a) On demand: the first call during the window creates it (insert-if-absent on the unique date). No scheduler.
     - (b) A scheduler creates it at 00:00 UTC, plus once at startup in case the app was down at midnight.
     - (c) Both: the scheduler creates it ahead of time, and (a) is the fallback.
   - **Recommended:** (a). It can't miss a day, has no midnight race between instances, and is one code path. (b) misses the day if the job fails, and with several app instances each runs the job. (c) is (a) plus a job that adds nothing. A scheduler may still come in Phase 12, to settle the tournament that just ended.
   - **Decided: (a).** On demand, by insert-if-absent on the unique date. No scheduler.
   - **Status:** Decided

3. **How concurrent first calls create one row.**
   - **Options:**
     - (a) Read, then `INSERT … ON DUPLICATE KEY UPDATE id = id`, then read again. Each step is its own short transaction, and the method refuses to run inside a caller's transaction (`Propagation.NEVER`).
     - (b) JPA `save`, catch the duplicate-key exception, then read again in a new transaction (`REQUIRES_NEW`).
     - (c) `SELECT … FOR UPDATE` on the date, then insert if missing.
   - **Recommended:** (a). MySQL settles the race with the unique key, without an exception on the normal path or a second connection. (b) makes an expected race an exception. `REQUIRES_NEW` also holds two pool connections per request, which can exhaust the pool under load. (c) locks a row that doesn't exist yet, which in MySQL takes gap locks: two parallel first calls deadlock.
   - **Decided: (a).** Read, insert-if-absent, read; each step its own transaction, `Propagation.NEVER`.
   - **Status:** Decided

4. **What a tournament row stores.**
   - **Options:**
     - (a) The date, plus `starts_at` and `ends_at`.
     - (b) The date only; the times are computed when needed.
   - **Recommended:** (a). `project-overview.md` § Data gives a tournament "its start (00:00 UTC) and end (20:00 UTC)". Phase 12 can find ended tournaments with an indexed `ends_at <= now`, and a row reads clearly in the database. It costs 16 bytes a day.
   - **Decided: (a).** The date, `starts_at` and `ends_at`.
   - **Status:** Decided

5. **Outside the window, does asking for the current tournament create a row?** Between 20:00 and 24:00 UTC there is no running tournament.
   - **Options:**
     - (a) No: `currentTournament()` returns empty and writes nothing. A day only gets a row once someone calls during its window.
     - (b) Yes: it always returns today's row, creating it at any hour; callers check `isOpen` themselves.
   - **Recommended:** (a). Every caller that needs "the running tournament" (Phase 07 entry) gets one answer, and no row is ever created for a window that has closed. This fits the contract: a day nobody entered may have no row, which gives `TOURNAMENT_NOT_FOUND` on endpoint 7.
   - **Decided: (a).** Empty outside the window; nothing is written.
   - **Status:** Decided

## Out of Scope

- Any endpoint. The contract has none for the tournament itself. It shows up from Phase 07, in the EnterTournament response (`tournamentId`) and in `TOURNAMENT_NOT_ACTIVE`.
- Entering, groups and the `TOURNAMENT_NOT_ACTIVE` error: Phase 07.
- Settling a tournament that has ended, and any scheduler for it: Phase 12.
- Caching today's tournament in memory. One indexed read is cheap; a cache can come in Phase 14 if load tests ask for it.
- A way to pin the clock for local manual runs: still to be decided in Phase 12 (`context/docs/manual-api-testing.md` § Time).

## Notes

- Scope: the daily window as a tested rule, and the race-safe tournament row behind it. No HTTP surface. Phase 07 is the first caller.
- Depends on: Phase 02 (MySQL, `ddl-auto=validate`, Testcontainers), Phase 01 (the injected `Clock`).
- Constraints:
  - Never `Instant.now()` or `LocalDate.now()`. The service reads `clock.instant()`, and `TournamentSchedule` only takes instants and dates as arguments.
  - `TournamentSchedule` imports nothing from Spring, JPA or I/O. Coverage is mandatory: exactly at each boundary, just before and just after it.
  - The table is created in `mysql-db-dump.sql`, and Hibernate validates against it.
  - Package `tournament/` is new; this phase creates it (`coding-standards.md` § Project Rules).
  - `StatusController` stays untouched.
  - Look up with Context7:
    - the Hibernate 7 mapping of `Instant` to MySQL `DATETIME(6)` under `validate`;
    - `@Modifying` native queries with `@Transactional` on a Spring Data repository method;
    - `Propagation.NEVER`.

    If `validate` rejects `DATETIME(6)`, record the column type that works as a deviation.
  - Pinning the `Clock` in `TournamentServiceIT`: the app's `clock` bean has the same name as `FixedClockConfiguration`'s. Rename the test bean and mark it `@Primary`, or pin the clock another way, and record which.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up (`docker compose up --build -d`): `docker compose exec mysqldb mysql -uuser -ppassword mysql-db -e 'SHOW CREATE TABLE tournaments'` shows the table, the unique key and the check. Then stop the stack.
  - No manual API check: `context/docs/manual-api-testing.md` marks Phase 06 as internal.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.

- **Deviations recorded during implementation**
  - `currentTournament()` drops `@Transactional(propagation = NEVER)`, which made each call hold two pool connections.
    - NEVER opens a synchronization scope whose `EntityManager` kept one connection for the whole method, and the insert's transaction took a second. 20 parallel calls exhausted the 10-connection pool: 3 of 5 `TournamentServiceIT` runs timed out.
    - Instead the method checks `TransactionSynchronizationManager.isActualTransactionActive()` and throws `IllegalTransactionStateException`, so the rule and its test stay the same. Each repository call now holds a connection only while it runs.
  - `FixedClockConfiguration`'s bean is now `fixedClock` and `@Primary`, so ITs can pin it beside the app's `clock`.
  - Added in review: `create()` catches `PessimisticLockingFailureException` from the insert and goes on to the re-read. Parallel upserts on one new key can deadlock in MySQL; the winner's row is then committed. One unexplained `TournamentServiceIT` failure in about 86 runs fits this. Tested in `TournamentServiceTest`.

## History

- Phase 06 — Tournament Lifecycle: daily UTC window, race-safe day rows
