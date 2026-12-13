# Phase 11 — Group Rank

## Status

Complete

## Goals

Open Questions 1 and 2 below were both decided as recommended, and the Goals follow them.

- **`tournament/TournamentNotFoundException.java`:** moved here from `leaderboard/country/`, because both the country leaderboard and the rank throw it. It sits next to its entity, like `user/UserNotFoundException`. Only the package and imports change.
- **`tournament/group/ParticipationRepository.java`:** add `Optional<Participation> findByTournamentIdAndUserId(long tournamentId, long userId)`.
- **`common/ErrorCode.java`:** add
  - `PARTICIPATION_NOT_FOUND` (404, "This user did not enter this tournament.");
  - `GROUP_NOT_STARTED` (409, "This group has not started, so it has no ranks.").
- **`leaderboard/group/RankUnavailableException.java`:** takes one of those two codes, like `EntryRejectedException` does for entry.
- **`leaderboard/group/GroupRanking.java`:** pure class. `static int rankOf(long userId, List<GroupLeaderboardEntry> entries)` returns the user's position in the sorted list, starting at 1. A user who isn't in the list is a bug, and throws `IllegalStateException`. Phase 13 can use it to pick the reward.
- **`leaderboard/group/GroupRankResponse.java`:** record `(long userId, long tournamentId, long groupId, int rank, int score)`, as in `api-contract.md`.
- **`leaderboard/group/GroupRankService.java`:** `rankOf(long userId, long tournamentId)`, `@Transactional(readOnly = true)` (see Lookup).
- **`leaderboard/group/GroupRankController.java`:** `GET /api/v1/users/{userId}/tournaments/{tournamentId}/rank`, both path variables `@Positive long`.
- **`context/api-contract.md`:**
  - endpoint 5: drop the ⚠️ OQ 3 and 6 markers, and list the order of the checks;
  - error table: drop the marker on `GROUP_NOT_STARTED`. The other OQ 3 markers stay until Phases 12 and 13.
- **`context/project-overview.md`:**
  - Open Question 6 becomes **Decided**.
  - Open Question 3 records that a group that never began has no ranks. It stays Open: the refund is Phase 12's.
- **`context/docs/manual-api-testing.md`:** rewrite the Phase 11 section so it runs as is after Phase 10, with exact expected ranks. It needs one user who never entered, picked from `users.txt`.
- **Tests:**
  - `leaderboard/group/GroupRankingTest.java` (pure): first, middle and last position; tied scores still get different ranks, in list order; a user who isn't in the list throws.
  - `leaderboard/group/GroupRankServiceTest.java`:
    - a started group → the rank and score of the asked user;
    - a waiting group → `GROUP_NOT_STARTED`;
    - no participation → `USER_NOT_FOUND`, `TOURNAMENT_NOT_FOUND` or `PARTICIPATION_NOT_FOUND`, in that order, so an unknown user in an unknown tournament gets `USER_NOT_FOUND`;
    - no leaderboard is read when there is no participation.
  - `leaderboard/group/GroupRankControllerTest.java` (`@WebMvcTest`): exact JSON; each 404 and the 409 in the error shape; `0`, `-1` and `abc` for either id → 400 with the right field, and the service is never called.
  - `leaderboard/group/GroupRankIT.java` (Testcontainers, fixed `Clock`):
    - every member's rank matches their position in `GET /groups/{groupId}/leaderboard`, ties included;
    - real-time: after a `POST /level-ups` that overtakes another member, the next read shows both new ranks;
    - a past tournament's rank and score are still served, and differ from the same user's rank in today's tournament;
    - a waiting group → 409, both in today's tournament and in a past one that never filled;
    - a user who didn't enter, an unknown user and an unknown tournament → their own 404s.

## Contract

Endpoint 5, `GET /api/v1/users/{userId}/tournaments/{tournamentId}/rank`, as `api-contract.md` already defines it. No request body.

```json
{ "userId": 4, "tournamentId": 1, "groupId": 1, "rank": 2, "score": 4 }
```

Checks run in this order, stopping at the first failure:

| Input | Result |
| --- | --- |
| `0`, negative or not a number, for either id | `400` `VALIDATION_FAILED` |
| An unknown user | `404` `USER_NOT_FOUND` |
| An unknown tournament | `404` `TOURNAMENT_NOT_FOUND` |
| A user who didn't enter that tournament | `404` `PARTICIPATION_NOT_FOUND` |
| A group that hasn't begun, or never filled | `409` `GROUP_NOT_STARTED` |
| A member of a started group, tournament running or past | `200`, `rank` 1–5 |

While the tournament runs, the rank is live and can change with the next level-up. It stops changing when scoring stops at 20:00 UTC.

## Lookup

1. Find the participation by (tournament, user).
2. If there is none, find out why: check that the user exists, then the tournament, and throw the matching 404. A participation's foreign keys guarantee that both exist, so a successful request skips these checks.
3. Read the group with `GroupLeaderboardService.leaderboardOf(groupId)`. If `startedAt` is null, throw `GROUP_NOT_STARTED`.
4. `rank` is the user's position in `entries`, and `score` is that entry's score.

- **One tie rule.** The order comes only from the `ORDER BY` of `findGroupEntries` (Phase 09), so a rank can't disagree with the leaderboard. A separate "count who is ahead of me" query would repeat the rule.
- **One snapshot.** `startedAt`, `rank` and `score` come from one `leaderboardOf` call, which reads them in a single transaction.
- **No `Clock`.** A past tournament is read exactly like the current one.

## Performance

- **Index path:** one row through `uk_participations_tournament_user`, then the leaderboard's 11 rows (group, five members, five users). The cost doesn't grow with the number of players or past tournaments.
- The five user rows only add usernames, which a rank doesn't need. That is the price of one shared query, and they are primary-key reads.
- **No locks.** A rank read never blocks a level-up or an entry, and is never blocked by one.

## Open Questions

Both settled on 2026-12-13, as recommended.

1. **Where a past tournament's rank comes from** (project Open Question 6).
   - **Options:**
     - (a) Computed from the group's five rows on every read, the same way for running and past tournaments. Participations are kept for good.
     - (b) Stored once, in a `final_rank` column, when the tournament closes. Running tournaments are computed, past ones read the column.
   - **Recommended:** (a). Scores stop changing at 20:00 UTC, so the computed rank stops too. It costs about 12 indexed rows and needs no closing job. (b) saves a few rows per read, but needs a job that stores the rank of every player, and a rule for reads between 20:00 and the end of that job. Phase 12 can still add the column if settlement needs it.
   - **Decided: (a).** Computed on every read. Participations are kept for good.
   - **Status:** Decided

2. **The rank in a group that never began** (the rank part of project Open Question 3).
   - **Options:**
     - (a) `409` `GROUP_NOT_STARTED`, for a group still waiting and for one that never filled.
     - (b) `200` with `rank: null` and `score: 0`.
     - (c) `200` with a rank by join order.
   - **Recommended:** (a). The competition never began (T4), so there is no rank, and the client gets a clear code. (b) makes every client handle a null. (c) shows a 1st place that wins nothing.
   - **Decided: (a).** `409` `GROUP_NOT_STARTED`, for waiting and never-filled groups.
   - **Status:** Decided

## Out of Scope

- Storing final ranks, and refunding groups that never filled: Phase 12.
- Rewards by rank: Phase 13.
- A `rank` field in the leaderboard entries: their order already shows it.
- A list of the tournaments a user played in. The client knows the tournament id from its EnterTournament response.
- Limiting who may read a user's rank: there is no authentication (project Open Question 17).

## Notes

- Scope: the group rank endpoint. One spec, no schema change.
- Depends on: Phase 09 (`GroupLeaderboardService`, the tie order), Phase 10 (`TournamentNotFoundException`), Phase 07a (`participations` and its unique keys), Phase 03 (error shape).
- Constraints:
  - `GroupRanking` imports nothing from Spring, JPA or I/O.
  - The tie rule stays in one place: no second `ORDER BY` and no sorting in Java.
  - The controller stays thin and never touches a repository.
  - With this phase `leaderboard/group` holds 10 classes, the most `coding-standards.md` suggests for one package.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included.
  - On a fresh stack: the Phase 07 to 11 sections of `context/docs/manual-api-testing.md`, in order.
  - `EXPLAIN` on the participation lookup with a few thousand rows: it uses `uk_participations_tournament_user`. The leaderboard query was checked in Phase 09 and doesn't change.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - Added a test the Goals don't list: `GroupRankIT.theFifthMemberGivesTheGroupItsRanks`. The same request goes from 409 to 200 when the group fills.
  - Review finding 1: `manual-api-testing.md`'s `scores` and `group_of` helpers (Phases 08 and 09) now read from `/dev/null`, so `docker compose exec` can't swallow the pasted lines after them.

## History
