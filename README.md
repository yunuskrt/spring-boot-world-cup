# World Cup — Backend

A Spring Boot REST API for a mobile game. It keeps each player's progress in MySQL and runs a daily World Cup tournament with real-time leaderboards.

- **Users:** created with 5,000 coins, level 1 and a random country. Each level-up adds 1 level and 25 coins.
- **Tournament:** open daily from 00:00 to 20:00 UTC. Entry needs level 20 and costs 1,000 coins. Players are matched into groups of five, one per country, and a group's scores count from the moment its fifth member joins.
- **Rewards:** after the end, 1st place in a group claims 10,000 coins and 2nd claims 5,000. A player must claim before entering the next tournament.
- **Leaderboards:** each group's leaderboard, the country leaderboard, and a player's rank in any tournament, all real-time.

Stack: Java 17, Spring Boot 4.2.0, MySQL 8.0.28, Docker Compose. MySQL is the only data store.

## Run it

```bash
docker compose up --build          # the app on :8080, MySQL initialized from mysql-db-dump.sql
curl localhost:8080/status         # Server is up!
```

After a schema change, run `docker compose down` first: the dump runs only when the `mysqldb` container is created.

**Postman:** import [`postman/world-cup.postman_collection.json`](postman/world-cup.postman_collection.json) and [`postman/world-cup.postman_environment.json`](postman/world-cup.postman_environment.json). The collection creates its own users and checks every response. It has two folders, because entries and claims need different times of day:

| Folder | Run it | Covers |
| --- | --- | --- |
| **Day** | between 00:00 and 20:00 UTC, on a fresh stack (`docker compose down`, then `up`) | users, level-ups, entries and matchmaking, scoring, both leaderboards, ranks, and every error these return |
| **After 20:01 UTC** | the same day, on the same stack | rewards for 1st, 2nd and 3rd, a repeated claim, the refund of a group that never filled, final ranks |

From the command line, with [Newman](https://github.com/postmanlabs/newman):

```bash
npx newman run postman/world-cup.postman_collection.json -e postman/world-cup.postman_environment.json \
  --folder Day --export-environment postman/day.run.json
# after 20:01 UTC, the same day:
npx newman run postman/world-cup.postman_collection.json -e postman/day.run.json --folder "After 20:01 UTC"
```

**Tests** (need Docker; integration tests start MySQL with Testcontainers):

```bash
./mvnw verify                      # unit and integration tests, format check, Checkstyle
./mvnw verify -Pload               # load measurement only, prints latency tables
```

The endpoints, request and response shapes, and every error code are in [`context/api-contract.md`](context/api-contract.md).

## How the code is organized

Package by feature, under `com.dreamgames.backendengineeringcasestudy`:

| Package | Holds |
| --- | --- |
| `user/` | create user, level-up |
| `tournament/` | the daily schedule and tournament rows; `entry/` (eligibility, fee), `group/` (matchmaking, scoring, refunds), `reward/` (claims) |
| `leaderboard/` | `group/` (group leaderboard, rank), `country/` (country totals) |
| `common/` | the error shape, typed business exceptions and the one `@RestControllerAdvice` |
| `config/` | the `Clock` and `RandomGenerator` beans, validated properties |

- **Rules are plain Java.** `TournamentSchedule`, `EntryEligibility`, `GroupRanking`, `CountryRanking` and `GroupReward` import nothing from Spring or JPA, and are unit tested without mocks.
- **Controllers stay thin.** They validate input and call one service method. Services return DTOs, never entities.
- **One error shape.** Every failure is a typed exception with a code, mapped to HTTP in one place: `{code, message, timestamp, path, fieldErrors}`.
- **Time and randomness are injected.** Nothing calls `Instant.now()`, so tests pin the clock at 19:59:59, 20:00 and 20:01.
- **`mysql-db-dump.sql` is the schema.** Hibernate only validates it.

## Design choices

**MySQL only, no Redis.** A group has five rows, so its leaderboard is one indexed query. Country totals are counters updated in the level-up's own transaction. A cache would add a second source of truth and rebuild logic, for reads that are already a few milliseconds.

**Level-ups** are one atomic `UPDATE … SET level = level + 1, coins = coins + 25`. The tournament point and the country counter are added in the same transaction, so parallel level-ups never lose a count.

**Country counters are sharded:** 16 rows per country and tournament, picked by user id. One hot row per country would serialize every scoring level-up in that country.

**Entering a tournament:**
- The user row is locked first, so one user's parallel entries run one at a time. A duplicate gets `ALREADY_ENTERED`.
- The fee is a conditional `UPDATE … WHERE coins >= 1000`, taken once and never below zero.
- Matchmaking takes a per-country lock row, then joins the oldest open group without that country. Each country's lock is split into 8 lanes, taken with `SKIP LOCKED`, so parallel entries from one country don't queue on one row. Unique keys on (group, country) and (tournament, user) are the safety net.
- The fifth member sets the group's start time in the same transaction.

**Ties.** Higher score first. On equal scores, whoever reached that score first ranks higher, then whoever joined first. The leaderboard's `ORDER BY` applies it, and ranks and rewards read the same order.

**Time boundaries.**
- The tournament window is [00:00, 20:00) UTC. The first request of the day creates the tournament row (insert-if-absent), so no scheduler is needed.
- Level-ups and entries time out after 10 seconds, so nothing commits much later than 20:00.
- Results are final at 20:01 UTC. Claims and refunds wait for that.

**Groups that never fill** are refunded 1,000 coins on the member's next level-up, entry or claim. Doing it on demand avoids a batch job at 20:01.

**Claims.** Every place in a started group claims, 3rd to 5th with no coins. This settles the tournament, so the user can enter the next one. A claim is a conditional `UPDATE` that sets `reward_claimed_at` only while it is `NULL`, so parallel claims pay once.

**The server is authoritative.** No request carries a level, coins, score, rank or time. Clients send only a username, and ids in the path.

## Assumptions

- **No authentication.** The brief defines no login, so the acting user is the `{userId}` in the path. "Secure" here means strict validation of every input, a server that computes every value, and error responses that never expose internals.
- **Every level-up call counts.** There is no idempotency key, so a client retry after a timeout levels up twice.
- **Usernames** are supplied by the client: 3–20 characters, letters, digits and `_`, unique regardless of case. The brief shows a username on the leaderboard but never says where it comes from.
- **Entering late is allowed** until 20:00, even though a late group may not fill. Its members get the refund.

## Testing

- **Unit tests** cover every rule class: the happy path, each rejection, and each boundary.
- **Integration tests** run against a real MySQL with Testcontainers.
- **Concurrency-sensitive writes** each have a parallel-request test: level-ups, fees, matchmaking, the group start, claims and refunds.
- **`TournamentDayLoadIT`** runs one whole tournament day over HTTP, every stage in parallel, and checks every coin, level, group, score and claim against MySQL.
- **`QueryPlanIT`** fills MySQL with 20,000 users and checks with `EXPLAIN` that every hot-path query uses its index.
- **Not covered by the Postman collection,** because they need another day or an exhausted balance: entering outside the window, re-entering before claiming, too few coins, and a past tournament's rank. The integration tests cover them with a fixed clock.

**Measured on one M1 laptop** (`./mvnw verify -Pload`), with 0 errors in every scenario:
- **At 50 clients:** level-ups 681/s (p95 118 ms), reads p95 under 50 ms, claims p95 81 ms.
- **At 200 clients:** level-ups 787/s (p95 521 ms), entries 415/s (p95 1.0 s).

The 200-client limit is the shared laptop and commit time. The full tables are in [`context/features/phase-14b-load-measurement.md`](context/features/phase-14b-load-measurement.md).

## Project docs

- [`context/project-overview.md`](context/project-overview.md): the domain rules, and every open question with its decision
- [`context/api-contract.md`](context/api-contract.md): endpoints, shapes and error codes
- [`context/features/`](context/features/): one spec per build phase, with what was measured or changed
