# Phase 09 — Group Leaderboard

## Status

Complete

## Goals

Open Questions 1 to 5 below were all decided as recommended, and the Goals follow them.

- **`tournament/group/ParticipationRepository.java`:** `findGroupEntries` orders by `p.score DESC, p.lastScoredAt, p.id` (Open Questions 1 and 2). Nothing else in the query changes.
- **`common/ErrorCode.java`:** add `GROUP_NOT_FOUND` (404, "No tournament group exists with this id.").
- **`leaderboard/GroupNotFoundException.java`:** extends `BusinessException`, like `UserNotFoundException`.
- **`leaderboard/GroupLeaderboardService.java`:** `leaderboardOf` throws `GroupNotFoundException` when the group doesn't exist, instead of the bare `orElseThrow()`. It stays one `readOnly` transaction.
- **`leaderboard/GroupLeaderboardController.java`:** `GET /api/v1/groups/{groupId}/leaderboard`, `@PathVariable @Positive long groupId`, returns `leaderboardOf(groupId)` with 200.
- **`context/api-contract.md`:**
  - drop the ⚠️ OQ 2 markers (Conventions, endpoint 4, `GroupRankResponse`);
  - drop the ⚠️ OQ 14 markers (endpoints 5, 6 and 7, `GroupLeaderboardResponse`);
  - drop the ⚠️ OQ 19 marker (Conventions);
  - endpoint 6 says a waiting group returns 200 with `startedAt: null` and every score 0.
- **`context/project-overview.md`:**
  - Open Questions 2, 14 and 19 become **Decided**.
  - Open Question 9 records the group leaderboard's decision (MySQL). It stays Open until Phase 10 decides the country leaderboard.
- **`context/docs/manual-api-testing.md`:** rewrite the Phase 09 section so it runs as is after the Phase 07 and 08 sections, using their `$A`, `$S1` and `others`. Its current `groups/1` is only a placeholder.
- **Tests:**
  - `leaderboard/GroupLeaderboardControllerTest.java` (`@WebMvcTest`):
    - 200 with every field of the contract's shape, entries in the order the service returns them;
    - a waiting group → `startedAt` is present and `null`;
    - unknown group → 404 `GROUP_NOT_FOUND` in the error shape;
    - `0`, `-1` and `abc` → 400 `VALIDATION_FAILED`, and the service is never called.
  - `leaderboard/GroupLeaderboardServiceTest.java`: an unknown group throws `GroupNotFoundException` and reads no entries.
  - `leaderboard/GroupLeaderboardIT.java` (Testcontainers, fixed `Clock`; groups filled through `Matchmaker`, and scores and times set with SQL where a test needs exact values):
    - different scores → highest first;
    - equal scores → the earlier `last_scored_at` first, even when that member joined later;
    - equal scores and equal times → join order;
    - a group that has just started, all at 0 → join order;
    - a waiting group → 200, `startedAt` null, 1–4 entries with score 0;
    - real-time: after each `POST /level-ups` by a member, the very next `GET` shows the new score and order;
    - only the asked group's members are listed when the tournament has other groups.

## Contract

Endpoint 6, `GET /api/v1/groups/{groupId}/leaderboard`, as `api-contract.md` already defines it. No request body. The shape is the one EnterTournament has returned since Phase 07b:

```json
{
  "tournamentId": 1,
  "groupId": 1,
  "startedAt": "2026-12-12T10:15:30Z",
  "entries": [
    { "userId": 4, "username": "player_4", "country": "FRANCE", "score": 3 },
    { "userId": 1, "username": "player_1", "country": "TURKEY", "score": 3 },
    { "userId": 2, "username": "player_2", "country": "GERMANY", "score": 0 }
  ]
}
```

Here users 4 and 1 both have 3 points, and user 4 got there first. The example is shortened: a started group always has five entries.

| Input | Result |
| --- | --- |
| A started group, running or past | `200`, five entries |
| A group still waiting | `200`, `startedAt: null`, 1–4 entries, every score 0 |
| An unknown id | `404` `GROUP_NOT_FOUND` |
| `0`, negative or not a number | `400` `VALIDATION_FAILED` |

EnterTournament's response uses the same query, but its order can't change: a group has no points until it starts, so every score in that response is 0 and join order decides.

## Ordering

`ORDER BY score DESC, last_scored_at, id`

1. **Score**, highest first (G2).
2. **`last_scored_at`**, earliest first: whoever reached that score first. It is the time of the member's last point, so it is the moment they reached their current score.
3. **Participation id**, the join order. Joins to one group run one at a time under the group's row lock, so ids follow the order of joining.

- `last_scored_at` is null only while the score is 0, so nulls are only ever compared with each other. MySQL's null ordering doesn't matter.
- The last key is unique, so the order is always total: two reads of the same data never disagree.

Phases 11 (rank), 12 (settlement) and 13 (rewards) must use this same order.

## Performance

- **Index path:** the group by primary key, its members through `uk_participations_group_country (group_id, country)`, then each user by primary key. At most 1 + 5 + 5 rows, whatever the size of the tables. Sorting five rows needs no index.
- **No locks.** Both reads are plain consistent reads, so a leaderboard never blocks a level-up or an entry, and is never blocked by one.
- **One snapshot.** Both queries run in one `readOnly` transaction, so `startedAt` and the entries agree.
- **Real-time.** The snapshot is taken at the first query, so it includes every level-up committed before the request reached the database. Nothing is cached.

## Open Questions

All settled on 2026-12-13, as recommended.

1. **Ties in a group** (project Open Question 2).
   - **Options:**
     - (a) Earlier `last_scored_at` first, then join order.
     - (b) Join order only: whoever entered first ranks higher.
     - (c) Shared ranks: tied members get the same rank, and possibly the same reward.
   - **Recommended:** (a). It rewards reaching the score first, and Phase 08 already stores the time. (b) lets an early entry win every tie. (c) can pay 10,000 coins to two users, and the brief speaks of one "first-place user".
   - **Decided: (a).** Earlier `last_scored_at` first, then join order.
   - **Status:** Decided

2. **Where the order is applied.**
   - **Options:**
     - (a) In SQL: the `ORDER BY` of `findGroupEntries`. Phases 11 and 13 read a rank as the position in that list.
     - (b) In a pure Java class, `GroupRanking`, that sorts the five entries. `findGroupEntries` then also has to return `last_scored_at`.
   - **Recommended:** (a). It is one added sort key on an existing query, and Phase 12 can use the same `ORDER BY` in SQL if it stores final ranks. (b) can be unit tested without a database, but needs a second internal record, because the response must not show `last_scored_at`.
   - **Decided: (a).** In SQL: the `ORDER BY` of `findGroupEntries`.
   - **Status:** Decided

3. **Where the group leaderboard is read from** (project Open Question 9, this leaderboard only).
   - **Options:**
     - (a) MySQL: the indexed five-row query above.
     - (b) Redis sorted sets: a new phase before this one, with its container, init script and rebuild logic.
   - **Recommended:** (a). The query reads about 11 rows by index, and is always consistent with the level-up that just committed. (b) adds a second write to every scoring level-up and a window where Redis and MySQL disagree. The country leaderboard sums many rows, so Phase 10 decides it separately.
   - **Decided: (a).** MySQL, the indexed five-row query. Phase 10 decides the country leaderboard.
   - **Status:** Decided

4. **How requests name a group and a tournament** (project Open Question 14).
   - **Options:**
     - (a) By server-assigned id: `/groups/{groupId}`, `/tournaments/{tournamentId}`. EnterTournament already returns both.
     - (b) Tournaments by date (`/tournaments/2026-12-12`), groups by id.
   - **Recommended:** (a). It is one rule for both, and the client already has the ids. (b) reads better for tournaments, but the client would have to work out the UTC date itself.
   - **Decided: (a).** Server-assigned ids for both groups and tournaments.
   - **Status:** Decided

5. **What "real-time" means** (project Open Question 19).
   - **Options:**
     - (a) Pull: every `GET` reflects all level-ups committed before it. No push.
     - (b) Push: WebSocket or server-sent events on every score change.
   - **Recommended:** (a). The brief names a request, `GetGroupLeaderboardRequest`, so the client asks and the server answers. (b) needs open connections for millions of players and a way to pass events between instances.
   - **Decided: (a).** Pull: every `GET` reflects all level-ups committed before it.
   - **Status:** Decided

## Out of Scope

- The country leaderboard, and where it is read from: Phase 10.
- `GET …/rank` and a `rank` field: Phase 11. The contract's leaderboard entry has no rank, since the order shows it.
- Freezing final scores and handling unfilled groups: Phase 12.
- Limiting who may read a group: there is no authentication (project Open Question 17).

## Notes

- Scope: the group leaderboard endpoint and the final tie order. No schema change.
- Depends on: Phase 08 (`participations.last_scored_at`), Phase 07b (`GroupLeaderboardService`, the response records, `findGroupEntries`), Phase 03 (error shape).
- Constraints:
  - The controller stays thin and never touches a repository.
  - The response shows only what G2 lists plus the ids and `startedAt`: never coins, level or `last_scored_at`.
  - No full-table scan and no N+1 query.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, Phase 07's and 08's tests included.
  - With the stack up: the Phase 07, 08 and 09 sections of `context/docs/manual-api-testing.md`, in order.
  - `EXPLAIN` on the leaderboard query in the running MySQL: `participations` uses `uk_participations_group_country`, `users` its primary key, and no table shows type `ALL`. On a nearly empty table MySQL may choose a scan anyway, so check it with a few thousand rows. Then stop the stack.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - Added a test the Goals don't list: `GroupLeaderboardIT.readsRacingTheGroupStartNeverMixTwoSnapshots`. It proves the "One snapshot" claim by reading while the fifth member joins, and fails if `leaderboardOf` loses its transaction.
  - `manual-api-testing.md`: also corrected outdated lines in the intro, the phase table and the Phase 08 section, whose level-ups now print level and coins.
  - `todo.md`: the deferred Redis line now says "before Phase 10", since this phase chose MySQL.

## History
