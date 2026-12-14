# Manual API Testing

What to check by hand after each phase: which endpoint, what to send, and what to expect.

The endpoints and error codes come from `context/api-contract.md`. If the contract changes, this file changes with it. The automated tests stay the real proof; these checks show the running app behaves the same way.

Some expectations rest on decisions recorded under Open Questions in `project-overview.md` (unfilled groups, claiming before re-entry). If a decision changes, this file changes with it.

## Setup

In zsh (the macOS default), run this once per terminal. Without it, the `#` comments in the blocks below break when pasted. Bash doesn't need it.

```bash
setopt interactivecomments
```

Start the stack. The app listens on :8080 and starts once `mysqldb` is healthy:

```bash
docker compose up --build -d
curl -s localhost:8080/status     # → Server is up!
```

Stop it:

```bash
docker compose down
```

- Compose keeps no MySQL data between runs, so every `docker compose up` starts with an empty database.
- `mysql-db-dump.sql` runs only when the `mysqldb` container is created. After a schema change (Phase 14b added `tournament_groups.lane`), run `docker compose down` first: `up --build` alone keeps the old container and its old schema, and the app then fails its schema check at startup.
- The examples use `jq` to pick fields out of JSON (`brew install jq`). It's optional.
- Add `-i` to any `curl` to see the HTTP status line.

## Phases at a glance

| Phase | Test by hand? | What to check |
| --- | --- | --- |
| 02 Persistence & Schema | Only the DB | `/status` works and the `users` table exists |
| 03 Error Shape & Validation | A little | An unknown path returns the error shape |
| **04 Create User** | **Yes** | `POST /api/v1/users` |
| **05 Update Level** | **Yes**, plus a parallel test | `POST /api/v1/users/{id}/level-ups` |
| 06 Tournament Lifecycle | No | It's internal. You'll see it work through Phase 07. |
| **07 Enter Tournament & Matchmaking** | **Yes** | `POST /api/v1/users/{id}/tournament-entries` |
| **08 Tournament Scoring** | **Yes** | Level-ups add score only once the group has begun |
| **09 Group Leaderboard** | **Yes** | `GET /api/v1/groups/{groupId}/leaderboard` |
| **10 Country Leaderboard** | **Yes** | `GET /api/v1/tournaments/{tournamentId}/country-leaderboard` |
| **11 Group Rank** | **Yes** | `GET /api/v1/users/{userId}/tournaments/{tournamentId}/rank` |
| **12 Tournament Settlement** | **Yes**, after 20:01 UTC | Unfilled groups' fees come back on the next level-up (see [Time](#time)) |
| **13 Claim Reward** | **Yes**, after 20:01 UTC | `POST /api/v1/users/{id}/reward-claims` |
| 14 Load & Concurrency Tests | Optional | Parallel `curl` loops: level-ups, entries (00:00–20:00 UTC), claims |
| 15 Docs & Postman | **Full run** | The whole Postman collection, start to finish |

Every error response, except from `/status`, has this shape:

```json
{ "code": "…", "message": "…", "timestamp": "…Z", "path": "/api/v1/…", "fieldErrors": [] }
```

`fieldErrors` is filled only for `VALIDATION_FAILED`.

## Phase 02 — Persistence & Schema

```bash
curl -s localhost:8080/status
docker compose exec mysqldb mysql -uuser -ppassword mysql-db -e 'SHOW CREATE TABLE users'
```

| Check | Expect |
| --- | --- |
| `/status` | `Server is up!` |
| `SHOW CREATE TABLE users` | `id`, `username`, `level`, `coins`, `country`, with `uk_users_username` and the three CHECK constraints |

## Phase 03 — Error Shape & Validation

```bash
curl -i localhost:8080/api/v1/nope
curl -i -X POST localhost:8080/status
```

| Input | Expect |
| --- | --- |
| A path that doesn't exist | **404**, `code: "NOT_FOUND"`, `fieldErrors: []` |
| `POST /status` (only `GET` exists) | **405** `METHOD_NOT_ALLOWED`, with an `Allow: GET` header |

Validation errors (400) and a wrong `Content-Type` (415) need an endpoint that takes a body: they are checked in Phase 04.

## Phase 04 — Create User

```bash
curl -s -X POST localhost:8080/api/v1/users \
  -H 'Content-Type: application/json' -d '{"username":"player_1"}'
```

| Input | Expect |
| --- | --- |
| `{"username":"player_1"}` | **201** `{id, username:"player_1", level:1, coins:5000, country}`, with `country` one of `TURKEY`, `UNITED_STATES`, `UNITED_KINGDOM`, `FRANCE`, `GERMANY` |
| The same username again | **409** `USERNAME_TAKEN` |
| `Player_1` after `player_1` (only the case differs) | **409** `USERNAME_TAKEN` |
| `"ab"` (too short) | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "username"` |
| A 21-character username (`a_username_of_21_chrs`) | **400** `VALIDATION_FAILED` |
| `"bad name!"` (space and `!`) | **400** `VALIDATION_FAILED` |
| `{}`, no body, or `{bad json` | **400** `VALIDATION_FAILED` |
| A `text/plain` body (`-H 'Content-Type: text/plain'`) | **415** `UNSUPPORTED_MEDIA_TYPE` |
| Extra fields such as `"coins": 99999` | Ignored. The user still starts with 5,000 coins. |

Create a few users and check that the countries vary.

## Phase 05 — Update Level

On a fresh stack the database is empty: create `player_1` first with the Phase 04 command, or every call returns **404**.

```bash
curl -s -X POST localhost:8080/api/v1/users/1/level-ups
```

| Input | Expect |
| --- | --- |
| An existing id | **200**, level +1 and coins +25 on each call |
| `999999` | **404** `USER_NOT_FOUND` |
| `0`, `-1` or `abc` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "userId"` |
| `GET` instead of `POST` | **405** `METHOD_NOT_ALLOWED` |

Parallel test: no level-up may be lost. Run it on a user still at level 1: before the rows above, or on a second new user (then use its id).

```bash
# fresh user 1 (level 1, 5000 coins): 50 level-ups, 10 at a time
seq 50 | xargs -P 10 -I{} curl -s -o /dev/null -X POST localhost:8080/api/v1/users/1/level-ups
curl -s -X POST localhost:8080/api/v1/users/1/level-ups
# expect level 52, coins 5000 + 51 × 25 = 6275
```

## Phase 07 — Enter Tournament & Matchmaking

Run this on a fresh stack (`docker compose down`, then `docker compose up --build -d`) and before 20:00 UTC (23:00 Turkey time). The commands work in bash and zsh (after the `setopt` line in [Setup](#setup)), and need `jq`. Run the blocks in order, in one terminal: later blocks use the variables and helpers from earlier ones.

### 1. Create users and pick who plays

Countries are random, so create 20 users and save each id with its country:

```bash
for i in $(seq 20); do
  curl -s -X POST localhost:8080/api/v1/users \
    -H 'Content-Type: application/json' -d "{\"username\":\"player_$i\"}" \
    | jq -r '"\(.id) \(.country)"'
done > users.txt

# the n-th user (default 1st) of a country
id_of() { awk -v c="$1" -v n="${2:-1}" '$2 == c && ++k == n { print $1 }' users.txt; }
# the most common country: with 20 users it has at least 4
SP=$(awk '{ print $2 }' users.txt | sort | uniq -c | sort -rn | awk 'NR == 1 { print $2 }')
A=$(id_of "$SP" 1); S1=$(id_of "$SP" 2); S2=$(id_of "$SP" 3)
# the first user of each of the other four countries
others() { for c in TURKEY UNITED_STATES UNITED_KINGDOM FRANCE GERMANY; do [ "$c" != "$SP" ] && id_of "$c"; done; }
echo "$SP: A=$A S1=$S1 S2=$S2 | others: $(others | tr '\n' ' ')"
```

`others` must print four ids. If it prints fewer, a country is missing: run `docker compose down`, start again, and repeat.

Two helpers for the rest of the section:

```bash
enter() { curl -s -w '  HTTP %{http_code}\n' -X POST localhost:8080/api/v1/users/$1/tournament-entries; }
# there's no "get user" endpoint: a level-up returns the coins (+25 per call)
coins() { curl -s -X POST localhost:8080/api/v1/users/$1/level-ups | jq .coins; }
```

### 2. Below level 20

Every user starts at level 1:

```bash
enter $A
coins $A
```

Expect **422** `LEVEL_TOO_LOW`, then **5025**: 5,000 untouched, plus the check's own +25.

### 3. Bring seven users to level 20

19 level-ups each:

```bash
for id in $A $S1 $S2 $(others); do
  for i in $(seq 19); do curl -s -o /dev/null -X POST localhost:8080/api/v1/users/$id/level-ups; done
done
```

Each now has 5,000 + 19 × 25 = 5,475 coins. `$A` has 5,500 and is at level 21, from step 2's check.

### 4. Enter

```bash
enter $A                                   # opens a group
coins $A                                   # fee taken
enter $A                                   # second entry
coins $A                                   # no second fee
enter $S1                                  # same country as $A
for id in $(others); do enter $id; done    # the other four countries
```

| Step | Expect |
| --- | --- |
| `enter $A` | **201** `{tournamentId, groupId, startedAt:null, entries:[{userId, username:"player_…", country, score:0}]}` |
| `coins $A` | **4525**: 5,500 − 1,000 + 25 |
| `enter $A` again | **409** `ALREADY_ENTERED` |
| `coins $A` again | **4550**: only the check's +25, no second fee |
| `enter $S1` | **201**, a **different** `groupId`: `$A`'s group is still waiting, but already has their country |
| The four others | **201**, all in `$A`'s `groupId`, with 2, 3, 4 and 5 entries. `startedAt` stays `null` until the last one, which has it set and lists 5 countries in join order. |

Note the `tournamentId` and `groupId`: the next phases use them.

### 5. Errors

```bash
enter 999999
enter 0; enter -1; enter abc
curl -s -w '  HTTP %{http_code}\n' localhost:8080/api/v1/users/$A/tournament-entries   # GET
```

| Input | Expect |
| --- | --- |
| `999999` | **404** `USER_NOT_FOUND` |
| `0`, `-1` or `abc` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "userId"` |
| `GET` instead of `POST` | **405** `METHOD_NOT_ALLOWED` |

### 6. Parallel entries take the fee once

`$S2` is at level 20 and hasn't entered yet:

```bash
seq 10 | xargs -P 10 -I{} curl -s -o /dev/null -w '%{http_code}\n' \
  -X POST localhost:8080/api/v1/users/$S2/tournament-entries | sort | uniq -c
coins $S2
```

Expect **1 × 201** and **9 × 409**, then **4500**: 5,475 − 1,000 + 25, the fee taken exactly once.

### Not checked by hand

- `INSUFFICIENT_COINS`: a user can't drop below 1,000 coins without playing several tournaments. The automated tests cover it.
- `TOURNAMENT_NOT_ACTIVE`: only happens after 20:00 UTC (see [Time](#time)). The automated tests cover it.
- `UNCLAIMED_REWARD`: any place in a started group entering the next day without claiming. It needs the next day, so the automated tests cover it.

## Phase 08 — Tournament Scoring

Read the scores straight from MySQL: the API never shows `last_scored_at`. Run the Phase 07 section first, in the same terminal and from the project folder: it leaves `$A`'s group started and `$S1`'s group waiting.

```bash
scores() {
  docker compose exec -T mysqldb mysql -uuser -ppassword mysql-db -N -e \
    "SELECT user_id, score, last_scored_at FROM participations WHERE user_id IN ($(echo "$@" | tr ' ' ','))" 2>/dev/null </dev/null
}
for id in $A $S1; do
  for i in $(seq 3); do curl -s -X POST localhost:8080/api/v1/users/$id/level-ups | jq -c '{id, level, coins}'; done
done
scores $A $S1
```

| Situation | Expect |
| --- | --- |
| `$A`'s 3 level-ups | levels **24, 25, 26** and coins **4575, 4600, 4625** |
| `$S1`'s 3 level-ups | levels **21, 22, 23** and coins **4500, 4525, 4550**: they rise even though the group is waiting |
| `scores`: `$A`, in a started group | score **3**, `last_scored_at` set |
| `scores`: `$S1`, in a waiting group | score **0**, `last_scored_at` `NULL` |
| Level-up at or after 20:00 UTC | Level and coins rise, the score doesn't (see [Time](#time); the automated tests cover it) |

## Phase 09 — Group Leaderboard

Run the Phase 07 and 08 sections first, in the same terminal. They leave `$A`'s group started, with `$A` on 3 points and the other four members on 0, and `$S1`'s group waiting.

```bash
group_of() {
  docker compose exec -T mysqldb mysql -uuser -ppassword mysql-db -N -e \
    "SELECT group_id FROM participations WHERE user_id = $1" 2>/dev/null </dev/null
}
board() { curl -s localhost:8080/api/v1/groups/$1/leaderboard | jq -r '.entries[] | "\(.userId) \(.country) \(.score)"'; }
up() { for i in $(seq $2); do curl -s -o /dev/null -X POST localhost:8080/api/v1/users/$1/level-ups; done; }

G=$(group_of $A); W=$(group_of $S1)
O1=$(others | sed -n 1p); O2=$(others | sed -n 2p)
echo "group=$G waiting=$W A=$A O1=$O1 O2=$O2"
```

### 1. Order and ties

```bash
curl -s localhost:8080/api/v1/groups/$G/leaderboard | jq
up $O2 3; board $G; echo      # ties with $A on 3
up $O1 4; board $G; echo      # takes the lead with 4
up $A 1;  board $G            # ties with $O1 on 4
```

| Step | Expect |
| --- | --- |
| First read | **200**, `startedAt` set, 5 entries: `$A` with 3, then the others with 0 in join order |
| `$O2` reaches 3 | `$A` 3, `$O2` 3: `$A` got there first |
| `$O1` reaches 4 | `$O1` 4, `$A` 3, `$O2` 3 |
| `$A` reaches 4 | `$O1` 4, `$A` 4, `$O2` 3: `$O1` got there first, even though `$A` joined the group earlier |

Each read comes right after the level-ups and already shows them.

### 2. Waiting group and errors

```bash
curl -s localhost:8080/api/v1/groups/$W/leaderboard | jq
for id in 999999 0 -1 abc; do curl -s -w '  HTTP %{http_code}\n' localhost:8080/api/v1/groups/$id/leaderboard; done
```

| Input | Expect |
| --- | --- |
| `$W`, the waiting group | **200**, `startedAt: null`, every score 0 |
| `999999` | **404** `GROUP_NOT_FOUND` |
| `0`, `-1` or `abc` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "groupId"` |

## Phase 10 — Country Leaderboard

Run the Phase 07, 08 and 09 sections first, once each, in the same terminal. They leave one started group, with `$A` and `$O1` on 4 points, `$O2` on 3 and the other two members on 0. `$SP` is the country of `$A`, `$S1` and `$S2`.

```bash
countries() { curl -s localhost:8080/api/v1/tournaments/$1/country-leaderboard | jq -r '.entries[] | "\(.country) \(.score)"'; }
T=$(curl -s localhost:8080/api/v1/groups/$G/leaderboard | jq .tournamentId)
echo "tournament=$T, \$A and \$S1 play for $SP"
```

### 1. Totals

```bash
curl -s localhost:8080/api/v1/tournaments/$T/country-leaderboard | jq
up $A 2;  countries $T; echo      # a started group
up $S1 2; countries $T; echo      # same country, but a waiting group
board $G                          # the only started group
```

| Step | Expect |
| --- | --- |
| First read | **200**, 5 entries with scores **4, 4, 3, 0, 0**. Equal scores follow the order Turkey, United States, United Kingdom, France, Germany. |
| `$A` scores 2 more | `$SP` first with **6**, then **4, 3, 0, 0** |
| `$S1` levels up twice | No change: their group is still waiting |
| `board $G` | The same country and score pairs: with one started group, each total is that member's score |

### 2. Errors

```bash
for id in 999999 0 -1 abc; do curl -s -w '  HTTP %{http_code}\n' localhost:8080/api/v1/tournaments/$id/country-leaderboard; done
```

| Input | Expect |
| --- | --- |
| `999999` | **404** `TOURNAMENT_NOT_FOUND` |
| `0`, `-1` or `abc` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "tournamentId"` |

## Phase 11 — Group Rank

Run the Phase 07 to 10 sections first, once each, in the same terminal. They leave the started group with `$A` on 6 points, `$O1` on 4, `$O2` on 3 and the other two members on 0. `$S1`'s group is still waiting.

```bash
rank() { curl -s -w '  HTTP %{http_code}\n' localhost:8080/api/v1/users/$1/tournaments/$2/rank; }
O3=$(others | sed -n 3p); O4=$(others | sed -n 4p)
# a user who never entered
N=$(awk '{ print $1 }' users.txt | grep -vxF "$(printf '%s\n' $A $S1 $S2 $(others))" | head -1)
echo "A=$A O1=$O1 O2=$O2 O3=$O3 O4=$O4 N=$N"
```

### 1. Ranks

```bash
for id in $A $O1 $O2 $O3 $O4; do rank $id $T; done
up $O2 4; rank $O2 $T; rank $A $T      # overtakes $A
board $G
```

| Step | Expect |
| --- | --- |
| The five members | **200** `{userId, tournamentId, groupId, rank, score}`, with ranks **1, 2, 3, 4, 5** and scores **6, 4, 3, 0, 0**. `$O3` and `$O4` are tied on 0, so join order decides. |
| `$O2` scores 4 more | `$O2` has rank **1** and score **7**, `$A` has rank **2** and score **6** |
| `board $G` | The same order: `$O2`, `$A`, `$O1`, `$O3`, `$O4` |

### 2. No rank

```bash
rank $S1 $T                                # waiting group
rank $N $T                                 # never entered
rank $A 999999; rank 999999 $T; rank 999999 999999
for id in 0 -1 abc; do rank $id $T; rank $A $id; done
```

| Input | Expect |
| --- | --- |
| `$S1`, in a waiting group | **409** `GROUP_NOT_STARTED` |
| `$N`, who never entered | **404** `PARTICIPATION_NOT_FOUND` |
| An unknown tournament | **404** `TOURNAMENT_NOT_FOUND` |
| An unknown user, with a known or an unknown tournament | **404** `USER_NOT_FOUND` |
| `0`, `-1` or `abc`, for either id | **400** `VALIDATION_FAILED`, `fieldErrors[0].field` is `userId` or `tournamentId` |

A past tournament's rank needs a second day, so it isn't checked by hand. The automated tests cover it.

## Phase 12 — Tournament Settlement

Run the Phase 07 to 11 sections before 23:00 Turkey time (20:00 UTC). Then run this section after 23:01 (20:01 UTC, when results are final), on the same stack and in the same terminal. `$S1` and `$S2` are each alone in a group that never filled; `$A`'s group started.

```bash
db() { docker compose exec -T mysqldb mysql -uuser -ppassword mysql-db -N -e "$1" 2>/dev/null </dev/null; }
for id in $S1 $S2; do db "SELECT coins FROM users WHERE id = $id"; coins $id; coins $id; echo; done
db "SELECT user_id, refunded_at FROM participations WHERE user_id IN ($S1, $S2, $A)"
for id in $A $O1 $O2; do rank $id $T; done
up $A 3; for id in $A $O1 $O2; do rank $id $T; done
coins $N
```

| Step | Expect |
| --- | --- |
| `$S1`, `$S2`: stored coins, then two level-ups | *X*, then ***X* + 1,025** (the fee back, plus 25), then ***X* + 1,050**: the refund is paid once |
| `refunded_at` | `$S1` and `$S2`: the time of their first level-up above, in UTC. `$A`: `NULL`, their group started |
| Ranks, before and after `$A`'s 3 level-ups | Unchanged both times: `$O2` rank **1** with **7**, `$A` rank **2** with **6**, `$O1` rank **3** with **4**. Scoring stopped at 20:00 UTC |
| `coins $N`, who never entered | Only **+25** |

A refund paid by the next day's entry, and a group whose fifth member joins after 20:00, can't be timed by hand. The automated tests cover them.

## Phase 13 — Claim Reward

Run this section after the Phase 12 section, after 23:01 Turkey time (20:01 UTC), on the same stack and in the same terminal. The started group finished with `$O2` 1st on 7, `$A` 2nd on 6, `$O1` 3rd on 4. `$S1`'s refund was paid in Phase 12. Before 23:01, `claim $A` gets **409** `TOURNAMENT_NOT_ENDED`.

```bash
claim() { curl -s -w '  HTTP %{http_code}\n' -X POST localhost:8080/api/v1/users/$1/reward-claims; }
stored() { db "SELECT coins FROM users WHERE id = $1"; }
for id in $O2 $A $O1; do stored $id; done
seq 10 | xargs -P 10 -I{} curl -s -X POST localhost:8080/api/v1/users/$O2/reward-claims | jq -r '.code // "OK"' | sort | uniq -c
stored $O2
claim $A; claim $O1; claim $O1
claim $S1; claim $N
claim 999999; for id in 0 -1 abc; do claim $id; done
db "SELECT user_id, reward_claimed_at FROM participations WHERE user_id IN ($O2, $A, $O1, $O3, $O4)"
```

| Step | Expect |
| --- | --- |
| Stored coins of `$O2`, `$A`, `$O1` | *X*, *Y*, *Z* |
| 10 parallel claims by `$O2` (1st) | `1 OK` and `9 REWARD_ALREADY_CLAIMED`; then `stored $O2` is ***X* + 10,000**: paid once |
| `claim $A` (2nd) | **200**, `coins` ***Y* + 5,000** |
| `claim $O1` (3rd), twice | **200** with `coins` *Z* unchanged, then **409** `REWARD_ALREADY_CLAIMED` |
| `$S1` (refund already paid), `$N` (never entered) | **409** `NO_REWARD_TO_CLAIM` |
| An unknown user | **404** `USER_NOT_FOUND` |
| `0`, `-1` or `abc` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field` is `userId` |
| `reward_claimed_at` | Set for `$O2`, `$A` and `$O1`; `NULL` for `$O3` and `$O4`, who haven't claimed |

If the Phase 12 section was skipped, `claim $S1` pays the pending refund instead: **200**, coins +1,000. A second claim then gets `NO_REWARD_TO_CLAIM`.

Any place in a started group that enters the next day without claiming gets **409** `UNCLAIMED_REWARD`. It needs the next day, so the automated tests cover it.

## Phase 14 — Load & Concurrency Tests

The proof is automated, and runs in `./mvnw verify`:

- `TournamentDayLoadIT` runs one tournament day over HTTP, every stage in parallel: entries, play, level-ups after 20:00, claims and refunds at 20:01, and the next day's entries. It then checks coins, levels, groups, scores, country totals, claims, refunds and re-entry against MySQL.
- `QueryPlanIT` fills MySQL with 20,000 users and runs `EXPLAIN` on every hot-path statement: no full scan, and each one uses its named index.

Load numbers are opt-in: `./mvnw verify -Pload` runs only `LoadMeasurementIT`, five scenarios at 50 and 200 clients, and prints a table per scenario (`-Dload.clients=50` for one level). The recorded tables are in `context/features/phase-14b-load-measurement.md`.

### By hand

Three parallel `curl` checks against the running stack. Each stands alone and creates its own users, so they can run in any order on one fresh stack (`docker compose down`, then `docker compose up --build -d`). They need `jq`, and run from the project folder so `docker compose exec` finds `mysqldb`. One helper for all three:

```bash
db() { docker compose exec -T mysqldb mysql -uuser -ppassword mysql-db -N -e "$1" 2>/dev/null </dev/null; }
```

#### 1. No lost level-ups (any time)

```bash
L=$(curl -s -X POST localhost:8080/api/v1/users -H 'Content-Type: application/json' -d '{"username":"race_levels"}' | jq .id)
seq 100 | xargs -P 20 -I{} curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/api/v1/users/$L/level-ups | sort | uniq -c
db "SELECT level, coins FROM users WHERE id = $L"
```

| Check | Expect |
| --- | --- |
| 100 level-ups, 20 at a time | `100 200` |
| Level and coins | **101** and **7500**: 1 + 100 levels, 5,000 + 100 × 25 coins |

#### 2. Entries: the fee once, and well-formed groups (00:00–20:00 UTC)

100 users, each brought to level 20. The first fires 10 entries at once; then the other 99 enter at once.

```bash
for i in $(seq 100); do
  curl -s -X POST localhost:8080/api/v1/users -H 'Content-Type: application/json' -d "{\"username\":\"race_$i\"}" | jq -r .id
done > race.txt
# 19 level-ups each, 10 users at a time
xargs -P 10 -I{} sh -c 'for i in $(seq 19); do curl -s -o /dev/null -X POST localhost:8080/api/v1/users/{}/level-ups; done' < race.txt
F=$(head -1 race.txt)
# one user, 10 entries at once
seq 10 | xargs -P 10 -I{} curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/api/v1/users/$F/tournament-entries | sort | uniq -c
db "SELECT coins FROM users WHERE id = $F"
# the other 99, all at once
tail -n +2 race.txt | xargs -P 20 -I{} curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/api/v1/users/{}/tournament-entries | sort | uniq -c
IDS=$(paste -sd, race.txt)
db "SELECT country, COUNT(*) FROM participations WHERE user_id IN ($IDS) GROUP BY country"
db "SELECT COUNT(*), COUNT(DISTINCT group_id) FROM participations WHERE user_id IN ($IDS)"
echo "-- same country twice in a group:"; db "SELECT group_id, country FROM participations GROUP BY group_id, country HAVING COUNT(*) > 1"
echo "-- over 5, or started not exactly when full:"; db "SELECT id FROM tournament_groups WHERE member_count > 5 OR (member_count = 5) <> (started_at IS NOT NULL)"
echo "-- member_count not matching rows:"; db "SELECT g.id FROM tournament_groups g WHERE g.member_count <> (SELECT COUNT(*) FROM participations p WHERE p.group_id = g.id)"
echo "-- groups by lane:"; db "SELECT lane, COUNT(*), SUM(started_at IS NOT NULL) FROM tournament_groups WHERE tournament_id = (SELECT MAX(id) FROM tournaments) GROUP BY lane"
```

| Check | Expect |
| --- | --- |
| 10 entries by one user | `1 201` and `9 409` (`ALREADY_ENTERED`) |
| That user's coins | **4475**: 5,000 + 19 × 25 − 1,000, the fee taken once |
| The other 99 at once | `99 201`: no **500**, so no parallel join broke the one-country-per-group key |
| Participations and groups | **100** participations. Groups: at least as many as the biggest country has users; a few more under load, as entries spread over matchmaking lanes |
| The three integrity queries | Print nothing: no country twice in a group, no group over 5, a start time exactly when full, and every `member_count` matches its rows |
| Groups by lane | Lane 0 has the most; entries that meet at once spread over the other lanes |

#### 3. A reward pays once (any time)

Results are final only after 20:01 UTC, so this check seeds a finished group in **yesterday's** tournament straight into MySQL: five users, one per country, scored 5 (Turkey) down to 1 (Germany). On a stack that already has yesterday's tournament, the seed fails on `uk_tournaments_date`: start a fresh stack.

```bash
db "
INSERT INTO users (username, level, coins, country) VALUES
  ('claim_tr', 30, 5000, 'TURKEY'), ('claim_us', 30, 5000, 'UNITED_STATES'), ('claim_uk', 30, 5000, 'UNITED_KINGDOM'),
  ('claim_fr', 30, 5000, 'FRANCE'), ('claim_de', 30, 5000, 'GERMANY');
SET @day = TIMESTAMP(UTC_DATE() - INTERVAL 1 DAY);
INSERT INTO tournaments (tournament_date, starts_at, ends_at) VALUES (DATE(@day), @day, @day + INTERVAL 20 HOUR);
SET @t = LAST_INSERT_ID();
INSERT INTO tournament_groups (tournament_id, member_count, started_at) VALUES (@t, 5, @day + INTERVAL 1 HOUR);
SET @g = LAST_INSERT_ID();
INSERT INTO participations (tournament_id, group_id, user_id, country, score, last_scored_at)
  SELECT @t, @g, id, country, FIELD(country, 'GERMANY', 'FRANCE', 'UNITED_KINGDOM', 'UNITED_STATES', 'TURKEY'), @day + INTERVAL 2 HOUR
  FROM users WHERE username LIKE 'claim%';"
db "SELECT id FROM users WHERE username LIKE 'claim%' ORDER BY id" > claim.txt
# 10 claims for each of the five members, all 50 at once
awk '{ for (i = 0; i < 10; i++) print }' claim.txt \
  | xargs -P 50 -I{} curl -s -X POST localhost:8080/api/v1/users/{}/reward-claims | jq -r '.code // "OK"' | sort | uniq -c
db "SELECT u.username, p.score, u.coins, p.reward_claimed_at IS NOT NULL FROM users u JOIN participations p ON p.user_id = u.id WHERE u.username LIKE 'claim%' ORDER BY p.score DESC"
```

| Check | Expect |
| --- | --- |
| 50 claims, 10 per member | `5 OK` and `45 REWARD_ALREADY_CLAIMED`: one success per member |
| `claim_tr`, 1st with 5 | **15000**: +10,000 once |
| `claim_us`, 2nd with 4 | **10000**: +5,000 once |
| `claim_uk`, `claim_fr`, `claim_de` | **5000**: 3rd to 5th claim with no coins |
| `reward_claimed_at` set | **1** for all five |

The load numbers come from `./mvnw verify -Pload`, not from `curl`: `xargs` starts a process per request, so it times `curl` more than the app.

## Phase 15 — Docs & Postman

The collection in `postman/` checks every response itself. Run it with [Newman](https://github.com/postmanlabs/newman) (`npx` fetches it), or import both files into the Postman app and run the folders there.

Start a fresh stack: the Day folder expects no open groups in today's tournament.

```bash
docker compose down && docker compose up --build -d
```

Between 00:00 and 20:00 UTC (03:00–23:00 Turkey time):

```bash
npx newman run postman/world-cup.postman_collection.json -e postman/world-cup.postman_environment.json \
  --folder Day --export-environment postman/day.run.json
```

After 20:01 UTC (23:01 Turkey time) the same UTC day, on the same stack:

```bash
npx newman run postman/world-cup.postman_collection.json -e postman/day.run.json --folder "After 20:01 UTC"
```

| Run | Pass when |
| --- | --- |
| Day | Every assertion passes: users, level-ups, entries filling one group of five, a waiting group, scores, both leaderboards, ranks 1–5, and every error code these endpoints return before 20:00 |
| After 20:01 UTC | Every assertion passes: +10,000 for 1st, +5,000 for 2nd, no coins for 3rd, `REWARD_ALREADY_CLAIMED`, the 1,000 refund once, then `NO_REWARD_TO_CLAIM`, final ranks |

`postman/day.run.json` holds the ids the second run needs; git ignores it. Each folder refuses to run outside its time window.

## Time

The tournament runs 00:00–20:00 UTC, which is **03:00–23:00 Turkey time (UTC+3)**.

Results are final at **20:01 UTC (23:01 Turkey time)**: 20:00 plus a 1-minute grace period, so level-ups and entries that started just before 20:00 have finished.

There is no way to pin the clock for local runs, and none is planned (Phase 12a decided against it). The automated tests prove the behaviour at and after 20:00 with a fixed `Clock`. To check it by hand (Phases 07, 08, 12, 13), test after 23:01 Turkey time.
