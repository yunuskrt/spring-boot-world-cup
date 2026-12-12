# Phase 08 — Tournament Scoring

## Status

Complete

## Goals

The Goals assume Open Questions 1 to 4 below are decided as recommended. If one is decided otherwise, the Goals change with it before `/feature load`.

- **`mysql-db-dump.sql`:** add `last_scored_at DATETIME(6) NULL` to `participations` (Open Question 3). It stays null until the first point.
- **`tournament/group/Participation.java`:** map `lastScoredAt` (`Instant`), getter only.
- **`tournament/group/ParticipationRepository.java`:** `int addPoint(long userId, LocalDate date, Instant now)`, `@Modifying`, native, one atomic statement:

  ```sql
  UPDATE participations p
  JOIN tournaments t       ON t.id = p.tournament_id
  JOIN tournament_groups g ON g.id = p.group_id
  SET p.score = p.score + 1, p.last_scored_at = :now
  WHERE t.tournament_date = :date AND p.user_id = :userId
    AND g.started_at IS NOT NULL
  ```

  It returns 1 when a point was added, and 0 when the user has no started group today.
- **`tournament/group/TournamentScorer.java`:** `void recordLevelUp(long userId)`, `@Transactional(propagation = MANDATORY)`, so it only ever runs inside the level-up's transaction (Open Question 4).
  1. `now = clock.instant()`.
  2. If `!TournamentSchedule.isOpen(now)`, return without touching the database (Open Question 2).
  3. `addPoint(userId, TournamentSchedule.dateOf(now), now)`. 0 rows is normal: no entry today, or the group is still waiting (Open Question 1).
- **`user/UserService.java`:** `levelUp` becomes `@Transactional(isolation = Isolation.READ_COMMITTED)` and calls `tournamentScorer.recordLevelUp(userId)` after the level/coins update and before the read-back. The response stays `UserProgressResponse`: the score isn't part of it.
- **`context/api-contract.md`:**
  - endpoint 2 drops the ⚠️ OQ 7, 8 marker and says a level-up adds score only while the group has begun and the clock is before 20:00 UTC;
  - Conventions keep ⚠️ OQ 2 until Phase 09 builds the ordering, but name the decided rule.
- **`context/project-overview.md`:**
  - Open Questions 7 and 8 become **Decided**.
  - Open Question 2 records the tie timestamp (`last_scored_at`). It stays Open until Phase 09 applies it.
  - Open Question 11 gains "Scoring (Phase 08): one atomic `UPDATE … JOIN` that adds the point only when the group has started, in the level-up's transaction".
- **`context/docs/manual-api-testing.md`:** the Phase 08 section checks scores with a `SELECT` on `participations`, since the group leaderboard endpoint comes in Phase 09.
- **Tests:**
  - `tournament/group/TournamentScorerTest.java` (Mockito, fixed `Clock`):
    - 10:15 UTC → `addPoint(userId, 2026-12-12, now)`;
    - exactly 00:00:00 → called with that day;
    - 19:59:59.999 → called;
    - exactly 20:00:00 and 23:30 → `addPoint` never called.
  - `user/UserServiceTest.java`: a level-up calls `recordLevelUp` after the update and before the read-back; an unknown user throws before scoring.
  - `tournament/group/TournamentScoringIT.java` (Testcontainers, fixed `Clock` at 10:15 UTC; users, tournament and joins created through the services):
    - a user who never entered: level-ups change level and coins only, and no participation row changes;
    - a member of a waiting group (fewer than 5): 3 level-ups → score 0, `last_scored_at` null;
    - a member of a started group: 3 level-ups → score 3, `last_scored_at` equal to the clock;
    - only today's participation scores: a row in yesterday's tournament (inserted directly) keeps its score;
    - **concurrency:** 50 parallel level-ups by one member of a started group → level +50, coins +1,250, score exactly 50;
    - **concurrency:** 20 parallel level-ups by a member of a group with 4 members, racing the fifth member's entry → no request fails, level +20, and the score is between 0 and 20 (each level-up counted or not, never half-applied).

## Contract

Endpoint 2, `POST /api/v1/users/{userId}/level-ups`, keeps its request and response. What changes is a side effect:

| When the level-up runs | Level / coins | Tournament score |
| --- | --- | --- |
| The user isn't in today's tournament | +1 / +25 | — |
| The user's group is still waiting for players | +1 / +25 | unchanged (Open Question 1) |
| The group has begun, before 20:00 UTC | +1 / +25 | **+1** |
| At or after 20:00 UTC | +1 / +25 | unchanged (Open Question 2) |

- "Before 20:00" is the clock reading when the level-up is processed, the same half-open window as entry: [00:00, 20:00).
- Only today's participation can score. Yesterday's group never gains points after its day.

## Concurrency

The invariant: N parallel level-ups by a member of a started group add exactly N points. A level-up racing the group's start is either counted or not, and its level and coins are applied either way.

- **One atomic statement** adds the point: `score = score + 1` runs under the participation's row lock, so no point is lost. Nothing is read in Java and written back.
- **Same transaction as level and coins.** The level-up is one transaction: users row, then participation row. A failure rolls back all three changes.
- **Racing the group start.** The `UPDATE … JOIN` reads `started_at` with a locking read. While the fifth member's entry holds the group row, the level-up waits, then sees the committed `started_at` and counts. A level-up that ran just before the entry sees `null` and doesn't count. Never half-applied.
- **No lock cycle.**
  - The level-up locks its own user row, then its own participation, then reads its group and tournament rows with shared locks.
  - An entry locks the entrant's user row, a country row, possibly `NEW_GROUP`, the group row, then inserts its participation.
  - An entry never touches another user's row or participation, so the level-up never holds anything an entry waits for.
- **Read committed** for the level-up transaction. Under MySQL's default `REPEATABLE READ`, the update would take a gap lock on `uk_participations_tournament_user` whenever the user has no participation today, the common case. That gap would block entries inserting nearby keys until the level-up commits. `READ COMMITTED` takes no gap locks.
- **Index path:** `tournaments.tournament_date` (unique) gives one tournament, then `uk_participations_tournament_user (tournament_id, user_id)` gives one participation, then the group's primary key. No scan.
- **Proof:** the two concurrency tests in `TournamentScoringIT`, plus Phase 07's entry tests still passing.

## Open Questions

To settle before `/feature load`, in English and Turkish via `AskUserQuestion`.

1. **Level-ups before the group begins** (project Open Question 7).
   - **Options:**
     - (a) No score until the fifth member joins: the group's `started_at` is the cutoff.
     - (b) Score from the moment of entry, even while the group waits.
   - **Recommended:** (a). It is T5's wording ("once the group has begun"). With (b), an early entrant in a slow group would already lead before the group exists as a competition.
   - **Decided: (a).** No score until the fifth member joins: `started_at` is the cutoff.
   - **Status:** Decided

2. **Level-ups at or after 20:00 UTC** (project Open Question 8).
   - **Options:**
     - (a) No score from exactly 20:00:00: the same [00:00, 20:00) window as entry. Level and coins still rise.
     - (b) Keep scoring until Phase 12's settlement job runs.
   - **Recommended:** (a). Final scores are then fixed by the clock alone, and Phase 12 can read them at any time after 20:00. (b) makes the result depend on when a job happens to run.
   - **Decided: (a).** No score from exactly 20:00:00, the same [00:00, 20:00) window as entry.
   - **Status:** Decided

3. **The timestamp for the tie rule** (project Open Question 2, applied in Phase 09).
   - **Options:**
     - (a) Decide the tie rule's input now: `last_scored_at`, set by the same statement that adds the point. Phase 09 orders by score, then `last_scored_at` (earlier first), then join order.
     - (b) Leave it to Phase 09, which then changes this phase's scoring statement and adds the column.
   - **Recommended:** (a). The column is written exactly where scores change, so the scoring statement is written once. Phase 09 only reads it.
   - **Decided: (a).** `last_scored_at` now, set by the scoring statement; Phase 09 reads it.
   - **Status:** Decided

4. **How a level-up reaches the scoring.**
   - **Options:**
     - (a) `UserService.levelUp` calls `TournamentScorer.recordLevelUp` directly. `MANDATORY` propagation makes it fail loudly if ever called outside a transaction.
     - (b) `UserService` publishes a `LevelCompletedEvent`; a tournament listener handles it synchronously in the same transaction.
   - **Recommended:** (a). The flow is readable top to bottom in one method. (b) removes the `user` → `tournament` dependency, but hides that a level-up writes scores, and a listener can be broken silently by a later `@Async` or `@TransactionalEventListener`.
   - **Decided: (a).** `UserService.levelUp` calls `TournamentScorer.recordLevelUp`, `MANDATORY` propagation.
   - **Status:** Decided

## Out of Scope

- Leaderboard ordering and `GET /groups/{groupId}/leaderboard`: Phase 09. The country totals: Phase 10.
- A per-country score counter, if Phase 10 chooses one: Phase 10 adds it to this statement.
- Freezing final scores and settling unfilled groups: Phase 12.
- Showing the score in the level-up response: the contract's `UserProgressResponse` has no score.

## Notes

- Scope: the scoring side effect of UpdateLevel, end to end. No new endpoint.
- Depends on: Phase 07 (`participations`, `tournament_groups.started_at`), Phase 06 (`TournamentSchedule`, `tournaments.tournament_date`), Phase 05 (`UserService.levelUp`).
- Constraints:
  - The server is authoritative: the client sends nothing new, and the score is computed only on the server.
  - Never read-modify-write the score in Java: one atomic `UPDATE`.
  - Time comes from the injected `Clock`; the window check reuses `TournamentSchedule.isOpen`.
  - Every column is created in `mysql-db-dump.sql`; Hibernate validates the new mapping.
  - `StatusController` stays untouched.
  - Look up with Context7:
    - a native `@Modifying` multi-table `UPDATE … JOIN` in Spring Data JPA, with `Instant` and `LocalDate` parameters;
    - `Propagation.MANDATORY` with `@Transactional`.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up: the Phase 08 checks in `context/docs/manual-api-testing.md` (scores read from MySQL). Then stop the stack.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - Review finding 1: `recordLevelUp(userId, newLevel)` skips at level ≤ 20 (`EntryEligibility.MINIMUM_LEVEL`). A user that low cannot have entered, so the update is never run. `UserService.levelUp` now reads the user back before scoring.

## History
