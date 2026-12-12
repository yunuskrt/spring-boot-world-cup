# Phase 07a — Groups & Matchmaking

## Status

Complete

## Goals

Both Open Questions below were decided as recommended on 2026-12-12, so the Goals stand as written.

- **`mysql-db-dump.sql`:** add `tournament_groups`, `participations` and `matchmaking_locks`, and seed the five lock rows (see [Schema](#schema)).
- **`tournament/group/TournamentGroup.java`:** an entity for `tournament_groups`: `id`, `tournamentId`, `memberCount`, `startedAt` (`Instant`, null until full).
  - Constant `SIZE = 5`, one per country (T3).
  - `static TournamentGroup openIn(long tournamentId)` makes a new group with 0 members.
  - Getters only.
- **`tournament/group/Participation.java`:** an entity for `participations`: `id`, `tournamentId`, `groupId`, `userId`, `country` (`Country`), `score` (starts at 0). Getters only, plus a constructor that takes everything but `id` and `score`.
- **`tournament/group/TournamentGroupRepository.java`:**
  - `lockCountry(String country)`: native `SELECT country FROM matchmaking_locks WHERE country = :country FOR UPDATE`.
  - `Optional<Long> findOpenGroupWithout(long tournamentId, String country)`: native, the oldest group of the tournament that hasn't started and has no member from that country:

    ```sql
    SELECT g.id FROM tournament_groups g
    WHERE g.tournament_id = :tournamentId AND g.started_at IS NULL
      AND NOT EXISTS (SELECT 1 FROM participations p
                      WHERE p.group_id = g.id AND p.country = :country)
    ORDER BY g.id LIMIT 1
    ```

  - `int addMember(long groupId)`: `@Modifying` JPQL `UPDATE TournamentGroup g SET g.memberCount = g.memberCount + 1 WHERE g.id = :groupId`.
  - `int markStarted(long groupId, Instant now)`: `@Modifying` JPQL `UPDATE TournamentGroup g SET g.startedAt = :now WHERE g.id = :groupId AND g.memberCount = 5 AND g.startedAt IS NULL`. It returns 1 only for the entry that filled the group.
- **`tournament/group/ParticipationRepository.java`:** `JpaRepository<Participation, Long>`. Phase 07b adds its queries.
- **`tournament/group/Matchmaker.java`:** `long join(long tournamentId, long userId, Country country)`, annotated `@Transactional(isolation = Isolation.READ_COMMITTED)`. Steps, in this order (see [Concurrency](#concurrency)):
  1. `lockCountry(country)`.
  2. `findOpenGroupWithout(tournamentId, country)`. If there is none, save `TournamentGroup.openIn(tournamentId)`.
  3. `addMember(groupId)`, which locks the group row.
  4. Save the `Participation`.
  5. `markStarted(groupId, clock.instant())`.
  6. Return the group id.
- **Test cleanup:** `src/test/java/.../DatabaseCleaner.java`, a test `@Component` that deletes all rows in foreign-key order (`participations`, `tournament_groups`, `tournaments`, `users`; never `matchmaking_locks`).
  - `TournamentServiceIT`, `CreateUserIT`, `LevelUpIT` and `UserRepositoryIT` call it in `@BeforeEach`, in place of their own deletes.
  - A plain `DELETE FROM tournaments` or `userRepository.deleteAll()` would now fail on the new foreign keys whenever another IT in the same Spring context left groups behind.
- **`context/project-overview.md`:**
  - Open Question 10 becomes **Decided**.
  - Open Question 11 gains "Matchmaking (Phase 07a): a per-country lock row, then the oldest open group without that country; unique (group, country) and (tournament, user) keys as the safety net".
- **`context/api-contract.md`:** endpoint 3 drops the ⚠️ OQ 10 marker.
- **Tests:** `tournament/group/MatchmakerIT.java` (Testcontainers, fixed `Clock`; tournament and user rows created directly):
  - the first join opens a group: 1 member, `started_at` null;
  - five users from five countries, one after another, share one group. It has 5 members, and its `started_at` equals the clock, set by the fifth join;
  - two users from the same country get two different groups;
  - **concurrency:** 50 parallel joins, 10 per country. The result is exactly 10 groups. Every group has 5 participations with 5 different countries, `member_count = 5` and `started_at` set, and no join failed;
  - **concurrency:** 10 parallel joins from one country give 10 groups of 1;
  - **concurrency:** 7 Turkish and 3 French users in parallel give 7 groups. No group holds two users of one country, and every group's `member_count` equals its participation count.

## Schema

```sql
CREATE TABLE IF NOT EXISTS tournament_groups (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_id BIGINT      NOT NULL,
    member_count  INT         NOT NULL,
    started_at    DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_tournament_groups_open (tournament_id, started_at, id),
    CONSTRAINT fk_tournament_groups_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT chk_tournament_groups_members CHECK (member_count BETWEEN 0 AND 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS participations (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_id BIGINT      NOT NULL,
    group_id      BIGINT      NOT NULL,
    user_id       BIGINT      NOT NULL,
    country       VARCHAR(20) NOT NULL,
    score         INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_participations_tournament_user (tournament_id, user_id),
    UNIQUE KEY uk_participations_group_country (group_id, country),
    KEY idx_participations_user (user_id),
    CONSTRAINT fk_participations_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT fk_participations_group FOREIGN KEY (group_id) REFERENCES tournament_groups (id),
    CONSTRAINT fk_participations_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_participations_score CHECK (score >= 0),
    CONSTRAINT chk_participations_country CHECK (country IN ('TURKEY', 'UNITED_STATES', 'UNITED_KINGDOM', 'FRANCE', 'GERMANY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS matchmaking_locks (
    country VARCHAR(20) NOT NULL,
    PRIMARY KEY (country)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO matchmaking_locks (country)
VALUES ('TURKEY'), ('UNITED_STATES'), ('UNITED_KINGDOM'), ('FRANCE'), ('GERMANY')
ON DUPLICATE KEY UPDATE country = country;
```

- **`tournament_groups`**, because `GROUP` is a MySQL keyword.
  - `idx_tournament_groups_open` serves the open-group search: tournament equality, `started_at IS NULL`, then id order.
  - `started_at` stays null until the fifth member joins (T4).
- **`participations`** is a user in a group: membership now, and score from Phase 08 on.
  - **`country`** is copied from the user, which is safe because a country never changes (U3). It is what lets the unique key below exist.
  - **`uk_participations_group_country`** means one user per country in a group. With five countries, that also caps a group at five members: no capacity check can be skipped or raced.
  - **`uk_participations_tournament_user`** means one entry per tournament (Phase 07b's `ALREADY_ENTERED`).
  - Both keys also index the group-member lookup and the already-entered lookup.
- **`matchmaking_locks`** has one row per country, seeded by the dump. It exists only to be locked: same-country joins wait on it.
  - It needs no tournament column, because only one tournament is ever open at a time (the [00:00, 20:00) window).
  - It has no entity, and Hibernate's `validate` doesn't check it.
- Columns for ranks, reward claims and score timestamps come with Phases 09, 12 and 13.

## Concurrency

The invariants under parallel joins:
- no two users of one country in a group;
- never more than five members;
- `member_count` always equals the group's participation count;
- `started_at` set exactly once, when the fifth member joins.

- **Same-country joins are serialized** by the `FOR UPDATE` on their country's lock row (Open Question 1).
  - Without it, every same-country entrant would pick the same oldest open group at once. One would win and the others would fail the unique key and retry: a thundering herd on exactly the busiest path.
  - With it, each join picks its group knowing every earlier same-country join.
- **Different countries run in parallel.** Two of them joining one group both run `addMember`, an atomic `member_count + 1` under the group's row lock, so the count is never lost.
- **No sixth member.** A group missing country C has at most four members, so only a C entrant can complete it, and C entrants are serialized.
- **`started_at` is set once.** `markStarted` runs after this entry's own `addMember`, while it still holds the group lock, and only matches `member_count = 5 AND started_at IS NULL`. Exactly one entry takes the count from 4 to 5.
- **Read committed** (Open Question 2). Under MySQL's default `REPEATABLE READ`, the open-group search could use a snapshot taken before the lock wait ended, and miss the previous same-country join. `READ COMMITTED` makes every read after a lock see the latest committed rows.
- **Lock order:** country row → group row (`addMember`) → participation insert.
  - The insert's foreign-key check takes a shared lock on the group row. If it ran before `addMember`, two joiners of one group would each hold that shared lock and wait for the other's exclusive one: a deadlock. Taking the exclusive lock first avoids it.
  - Phase 07b adds the user row in front of the country row.
- **Safety nets:** the two unique keys reject what the locks should already prevent. They are not the mechanism.
- **Throughput:** one serialized join per country at a time, each a few milliseconds long. Five countries run in parallel. Phase 14 measures it. Splitting each country's lock is the next step only if load tests ask for it.
  - **Open-group scan (review):** when one country runs ahead, every open group already has it, so its next entrant probes them all, twice (again under `NEW_GROUP`), before opening a group. The cost grows with the lead, possibly thousands of groups at scale. Phase 14 measures it. If it shows, the next step is a per-group record of the countries it still needs.
- **Proof:** the three concurrency tests in `MatchmakerIT`.

## Open Questions

Both were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`, each as recommended.

1. **How parallel entries are matched into groups** (project Open Questions 10 and 11).
   - **Options:**
     - (a) A lock row per country: same-country entries wait on it, then join the oldest open group without their country, or open one. Different countries run in parallel. Unique keys are the safety net.
     - (b) Lock the tournament row: every entry, of any country, waits for the one before it. No lock table.
     - (c) No lock: pick the oldest open group, insert, and when the (group, country) key rejects the insert, retry in a new transaction.
   - **Recommended:** (a). It gives the oldest-group-first order of project Open Question 10, with no retries and five-way parallelism. (b) is the simplest, but makes all entries one queue, about a fifth of (a)'s throughput. (c) has no queue, but under load every same-country entrant collides on the same group and retries again and again.
   - **Decided: (a).** A lock row per country, then the oldest open group without that country.
   - **Status:** Decided

2. **Transaction isolation for a join.**
   - **Options:**
     - (a) `READ COMMITTED` for this transaction: every read after a lock sees the latest committed rows.
     - (b) MySQL's default `REPEATABLE READ`, with every lock taken before the first plain read.
   - **Recommended:** (a). Correctness then doesn't hang on statement order, which Phase 07b and later phases will extend. (b) works today, but breaks silently the first time someone adds a read before the locks. `READ COMMITTED` also takes no gap locks, which means fewer lock waits on inserts.
   - **Decided: (a).** `READ COMMITTED` for the join transaction.
   - **Status:** Decided

## Out of Scope

- The endpoint, eligibility (level, coins), the fee, `ALREADY_ENTERED` and the response: Phase 07b.
- Scoring: Phase 08. Leaderboards and the tie rule: Phases 09 and 10.
- Groups that never fill: Phase 12.
- `UNCLAIMED_REWARD`: Phase 13.

## Notes

- Scope: groups, membership and the race-safe join. No HTTP and no coins. Phase 07b calls `Matchmaker.join` inside its entry transaction.
- Depends on: Phase 06 (`tournaments`, `TournamentService`), Phase 04 (`users`, `Country`).
- Package layout: `tournament/` already holds the five lifecycle classes, and Phase 07 adds about a dozen more. Past ~10 classes, `coding-standards.md` § Layout splits a feature into sub-packages: `tournament/group/` here, `tournament/entry/` in Phase 07b.
- Constraints:
  - Every table is created in `mysql-db-dump.sql`, and Hibernate validates the two entities.
  - Concurrency is explicit (`coding-standards.md` § Data): lock rows, atomic updates, unique keys. Never read-modify-write `member_count` in Java.
  - `Instant.now()` is never called: `started_at` comes from the injected `Clock`.
  - `StatusController` stays untouched.
  - Look up with Context7:
    - `@Transactional(isolation = READ_COMMITTED)` with `JpaTransactionManager` and Hibernate;
    - native `SELECT … FOR UPDATE` in a Spring Data query;
    - `Optional<Long>` from a native scalar query.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up: `SHOW CREATE TABLE` for the three tables, and `SELECT * FROM matchmaking_locks` shows five rows. Then stop the stack.
  - No manual API check: the endpoint comes in Phase 07b.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.

- **Deviations recorded during implementation**
  - A sixth lock row, `NEW_GROUP`, is taken only before opening a group. Under it, the open-group search runs again.
    - Without it, `MatchmakerIT`'s 50-join test made 12 groups, not 10. Different countries that found no open group at once each opened one, unable to see the other's uncommitted group.
    - That broke Open Question 1's rule "open a group only if none is available", and left players waiting longer for a start.
    - The lock is held to commit, so the re-check sees any group another country just opened. Lock order: country → `NEW_GROUP` (only when opening) → group → participation insert.
  - `matchmaking_locks`' column is `name`, not `country`, because the sixth row isn't a country. `lockCountry(country)` became `lock(name)`.
  - `markStarted` takes the group size as a parameter (`TournamentGroup.SIZE`), not a literal 5 in the JPQL.
  - `DatabaseCleaner` is a `@TestComponent`, imported explicitly by each IT, rather than a `@Component` found by scanning.

## History
