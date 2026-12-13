# API Contract

The controllers must match this file. When implementation changes an endpoint, update this file in the same turn (`ai-interaction.md` § Specs Track Reality).

Flows and rules come from `project-overview.md`. **⚠️ OQ n** marks a choice that rests on that file's Open Question *n*. It holds only if the Open Question is decided as recommended; if it is decided otherwise, this file changes with it.

## Conventions

- Base path: `/api/v1`. The starter's `/status` stays at the root, unchanged.
- Content type: `application/json`. `/status` returns `text/plain`.
- Times: ISO-8601 UTC strings (`2026-12-12T20:00:00Z`).
- Ids are server-generated positive integers, JSON numbers (Java `long`). Path ids are validated with `@Positive`.
- The user acting is named by `{userId}` in the path. There is no authentication **⚠️ OQ 17**.
- The server is authoritative. No request carries a level, coins, score, rank, reward, country or time. Endpoints with no request body take none.
- `Country` is a JSON string, one of: `TURKEY`, `UNITED_STATES`, `UNITED_KINGDOM`, `FRANCE`, `GERMANY`.
- Leaderboards are sorted by score, highest first. In a group, equal scores are ordered by who reached the score first (earlier `last_scored_at`), then by join order. Ranks start at 1 and follow the same order. Countries with equal totals follow the order of `Country` above.
- "Real-time" means every read reflects all level-ups committed before it. There is no push.
- Results are final at 20:00 UTC plus a grace period of 1 minute (`worldcup.tournament.results-grace`). A level-up or entry that read the clock before 20:00 can still commit just after it, but never more than 10 seconds later: those writes time out. Nothing that treats results as final (refunds, claims) runs before 20:01 UTC.

## Error shape

Every error response, for every endpoint except `/status`, has this one body:

```json
{
  "code": "INSUFFICIENT_COINS",
  "message": "Entering a tournament costs 1000 coins.",
  "timestamp": "2026-12-12T10:15:30Z",
  "path": "/api/v1/users/42/tournament-entries",
  "fieldErrors": []
}
```

| Field | Type | Notes |
| --- | --- | --- |
| `code` | `String` | One of the codes below. Clients branch on this. |
| `message` | `String` | Human-readable. Never contains stack traces, SQL, class names or other users' data. |
| `timestamp` | `Instant` | From the injected `Clock`. |
| `path` | `String` | The request path. |
| `fieldErrors` | `List<FieldError>` | Filled only for `VALIDATION_FAILED`, otherwise `[]`. |

`FieldError`: `field` (`String`, e.g. `username` or `userId`), `message` (`String`).

| Code | HTTP | When |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | A body, path or query value fails validation, or the body isn't valid JSON |
| `NOT_FOUND` | 404 | No endpoint matches the path |
| `USER_NOT_FOUND` | 404 | `{userId}` names no user |
| `TOURNAMENT_NOT_FOUND` | 404 | `{tournamentId}` names no tournament |
| `GROUP_NOT_FOUND` | 404 | `{groupId}` names no group |
| `PARTICIPATION_NOT_FOUND` | 404 | The user didn't enter that tournament |
| `METHOD_NOT_ALLOWED` | 405 | The path exists but not with this method |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | A request body is sent with a `Content-Type` other than `application/json` |
| `USERNAME_TAKEN` | 409 | Another user already has this username, regardless of case |
| `TOURNAMENT_NOT_ACTIVE` | 409 | Entry attempted outside 00:00–20:00 UTC |
| `ALREADY_ENTERED` | 409 | The user is already in a group of the current tournament |
| `UNCLAIMED_REWARD` | 409 | The user hasn't claimed their last tournament's result: any place in a group that started (T8) |
| `TOURNAMENT_NOT_ENDED` | 409 | A reward is claimed before its tournament's results are final, at 20:01 UTC (T7) |
| `NO_REWARD_TO_CLAIM` | 409 | The user's last group never started (its refund already paid), or the user never entered |
| `REWARD_ALREADY_CLAIMED` | 409 | The user's last reward has already been paid |
| `GROUP_NOT_STARTED` | 409 | A rank is asked for in a group that hasn't begun or never filled |
| `LEVEL_TOO_LOW` | 422 | The user is below level 20 (T2) |
| `INSUFFICIENT_COINS` | 422 | The user has fewer than 1,000 coins (T2) |
| `INTERNAL_ERROR` | 500 | Anything unexpected. The message is generic. |

## Endpoints

| # | Brief name | Method | Path | Request | Response | Errors |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | CreateUserRequest | `POST` | `/api/v1/users` | `CreateUserRequest` | `201` `UserProgressResponse` | `VALIDATION_FAILED`, `USERNAME_TAKEN` |
| 2 | UpdateLevelRequest | `POST` | `/api/v1/users/{userId}/level-ups` | — | `200` `UserProgressResponse` | `VALIDATION_FAILED`, `USER_NOT_FOUND` |
| 3 | EnterTournamentRequest | `POST` | `/api/v1/users/{userId}/tournament-entries` | — | `201` `GroupLeaderboardResponse` | `VALIDATION_FAILED`, `USER_NOT_FOUND`, `TOURNAMENT_NOT_ACTIVE`, `ALREADY_ENTERED`, `UNCLAIMED_REWARD`, `LEVEL_TOO_LOW`, `INSUFFICIENT_COINS` |
| 4 | ClaimRewardRequest | `POST` | `/api/v1/users/{userId}/reward-claims` | — | `200` `UserProgressResponse` | `VALIDATION_FAILED`, `USER_NOT_FOUND`, `NO_REWARD_TO_CLAIM`, `TOURNAMENT_NOT_ENDED`, `REWARD_ALREADY_CLAIMED` |
| 5 | GetGroupRankRequest | `GET` | `/api/v1/users/{userId}/tournaments/{tournamentId}/rank` | — | `200` `GroupRankResponse` | `VALIDATION_FAILED`, `USER_NOT_FOUND`, `TOURNAMENT_NOT_FOUND`, `PARTICIPATION_NOT_FOUND`, `GROUP_NOT_STARTED` |
| 6 | GetGroupLeaderboardRequest | `GET` | `/api/v1/groups/{groupId}/leaderboard` | — | `200` `GroupLeaderboardResponse` | `VALIDATION_FAILED`, `GROUP_NOT_FOUND` |
| 7 | GetCountryLeaderboardRequest | `GET` | `/api/v1/tournaments/{tournamentId}/country-leaderboard` | — | `200` `CountryLeaderboardResponse` | `VALIDATION_FAILED`, `TOURNAMENT_NOT_FOUND` |
| — | *(starter)* | `GET` | `/status` | — | `200` `text/plain` `Server is up!` | — |

Every endpoint can also return `NOT_FOUND`, `METHOD_NOT_ALLOWED` and `INTERNAL_ERROR`. Endpoints that take a body can also return `UNSUPPORTED_MEDIA_TYPE`.

### 1. Create user — `POST /api/v1/users`

- Creates a user with level 1 and 5,000 coins (U1), and a country picked by the injected `RandomGenerator` (U2).
- Returns `201` with the new user.
- The client supplies only the username. Usernames are unique regardless of case: once `player_1` exists, `Player_1` gets `USERNAME_TAKEN`. The name is stored and returned as typed.

### 2. Update level — `POST /api/v1/users/{userId}/level-ups`

- One call is one level completed: level +1, coins +25 (U5).
- If the user's group has begun and the clock reads before 20:00 UTC, it also adds 1 to their tournament score (T5). A level-up while the group is still waiting for players, or at or after 20:00 UTC, adds no score. Only today's tournament can score.
- Every call counts, including client retries: there is no idempotency key. A client that retries after a timeout may level up twice.
- If the user's last tournament group never started and its results are final (20:01 UTC), the 1,000-coin fee is refunded first, once. The response includes it.
- Returns the updated progress.
- The path is a sub-resource, `level-ups`, named as `coding-standards.md` § Naming does.

### 3. Enter tournament — `POST /api/v1/users/{userId}/tournament-entries`

- Enters the **current** tournament, which the server works out from the `Clock`. The client never names a tournament here.
- Checks run in this order, stopping at the first failure:
  1. `USER_NOT_FOUND`
  2. `TOURNAMENT_NOT_ACTIVE`
  3. `ALREADY_ENTERED`
  4. `UNCLAIMED_REWARD`
  5. `LEVEL_TOO_LOW`
  6. `INSUFFICIENT_COINS`
- After check 1, a pending refund from the user's last tournament is paid (see endpoint 2). Check 6 counts it, and a rejected entry rolls it back.
- On success:
  - the 1,000-coin fee is taken (T2);
  - the user goes into a group with no one from their country yet (T3): the oldest such group, or a new one. Under parallel entries it is the oldest in the matchmaking lane the entry locks (one of 8 per country), so a few more groups may open;
  - the response is `201` with that group's leaderboard. A group still waiting for players has `startedAt: null`, and every member has score 0.
- A failed entry takes no coins.
- A group whose fifth member joins at or after 20:00 UTC never starts. It has no ranks and no rewards.
- The path is user-scoped because the user is the actor **⚠️ OQ 17**. The alternative is `POST /api/v1/tournaments/current/entries` with `userId` in the body.

### 4. Claim reward — `POST /api/v1/users/{userId}/reward-claims`

- Claims the result of the user's **last** tournament, the one T8 refers to. The server finds that tournament itself, so the client sends no tournament id.
- T8 makes sure there is at most one unclaimed result at a time: entry is refused until it is claimed (endpoint 3, check 4).
- After check 1, a pending refund from an unfilled group is paid (see endpoint 2). The claim then answers `200` with the refund in the progress, and checks nothing else.
- Checks run in this order:
  1. `USER_NOT_FOUND`
  2. `NO_REWARD_TO_CLAIM` (never entered)
  3. `TOURNAMENT_NOT_ENDED` (results not final yet, before 20:01 UTC)
  4. `NO_REWARD_TO_CLAIM` (the group never started, and its refund was already paid)
  5. `REWARD_ALREADY_CLAIMED`
- On success it pays 10,000 coins for 1st place or 5,000 for 2nd (G4) and returns the updated progress. 3rd to 5th place also claim, with `200` and no coins: that settles the tournament, so the user can enter again. Rank follows the tie rule in Conventions.
- Of several parallel claims, for any place, exactly one succeeds and pays once. The others get `REWARD_ALREADY_CLAIMED`.

### 5. Get group rank — `GET /api/v1/users/{userId}/tournaments/{tournamentId}/rank`

- Returns the user's rank within their group in **any** tournament, past ones included. It is the user's position in the group's leaderboard, worked out on every read.
- Checks run in this order:
  1. `USER_NOT_FOUND`
  2. `TOURNAMENT_NOT_FOUND`
  3. `PARTICIPATION_NOT_FOUND`
  4. `GROUP_NOT_STARTED`
- While the tournament runs, the rank is live. Scoring stops at 20:00 UTC, and the rank is final from 20:01 UTC (see Conventions).
- Tournaments are named by id. The tournament id comes from the EnterTournament response.
- A group that hasn't begun, or never filled, has no ranks. That gives `GROUP_NOT_STARTED`.

### 6. Get group leaderboard — `GET /api/v1/groups/{groupId}/leaderboard`

- One group's leaderboard, real-time (G1–G3).
- A group still waiting for players returns `200` with `startedAt: null` and every score 0.
- Groups are named by their id. The group id comes from the EnterTournament response.
- Groups have their own top-level path because a group id is unique on its own. Nesting it under the tournament would add nothing.

### 7. Get country leaderboard — `GET /api/v1/tournaments/{tournamentId}/country-leaderboard`

- Per-tournament country totals, real-time (C1–C5).
- It sums the scores of the users in every started group of that tournament.
- It always lists all five countries, with 0 for a country with no score.
- The tournament is named by id.
- A day nobody entered may have no tournament row, which gives `TOURNAMENT_NOT_FOUND`.

### Starter — `GET /status`

From the starter's `StatusController`, which is never modified. It returns the plain text `Server is up!` and has no error shape.

## Shapes

All shapes are Java `record`s. Request records carry Bean Validation annotations.

### `CreateUserRequest`

| Field | Type | Constraints |
| --- | --- | --- |
| `username` | `String` | Required. 3–20 characters, `^[A-Za-z0-9_]+$`. Unique regardless of case (`USERNAME_TAKEN`). |

### `UserProgressResponse`

Returned by endpoints 1, 2 and 4: the brief's "progress data".

| Field | Type | Notes |
| --- | --- | --- |
| `id` | `long` | The unique user ID |
| `username` | `String` | |
| `level` | `int` | Starts at 1 |
| `coins` | `long` | Starts at 5,000 |
| `country` | `Country` | Fixed at creation |

### `GroupLeaderboardResponse`

Returned by endpoints 3 and 6.

| Field | Type | Notes |
| --- | --- | --- |
| `tournamentId` | `long` | |
| `groupId` | `long` | |
| `startedAt` | `Instant` | When the fifth member joined. `null` while the group is waiting. |
| `entries` | `List<GroupLeaderboardEntry>` | 1–5 entries, sorted as in Conventions |

### `GroupLeaderboardEntry`

| Field | Type | Notes |
| --- | --- | --- |
| `userId` | `long` | |
| `username` | `String` | |
| `country` | `Country` | |
| `score` | `int` | Tournament score, ≥ 0 |

### `GroupRankResponse`

| Field | Type | Notes |
| --- | --- | --- |
| `userId` | `long` | |
| `tournamentId` | `long` | |
| `groupId` | `long` | |
| `rank` | `int` | 1–5, by the tie rule in Conventions |
| `score` | `int` | The user's tournament score. Final once the tournament ends. |

### `CountryLeaderboardResponse`

| Field | Type | Notes |
| --- | --- | --- |
| `tournamentId` | `long` | |
| `entries` | `List<CountryLeaderboardEntry>` | Always 5 entries, sorted as in Conventions |

### `CountryLeaderboardEntry`

| Field | Type | Notes |
| --- | --- | --- |
| `country` | `Country` | The country name |
| `score` | `long` | Sum of that country's users' tournament scores (C2). `long`, because it sums across every group of the tournament. |

### `ErrorResponse` / `FieldError`

See [Error shape](#error-shape).
