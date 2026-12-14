## World Cup Backend — Specifications

A Spring Boot REST API that keeps mobile-game players' progress and runs a daily, country-against-country World Cup tournament with real-time leaderboards.

Source: `context/docs/case-study.pdf` (Dream Games — Backend Engineering Case Study). Where this file and the brief disagree, the brief wins.

---

## 📌 Core Idea

The game is played by tens of millions of players every day. The backend keeps each user's progress (level, coins, country) in MySQL, the main persistent storage. On top of that it runs the **World Cup**: a tournament held every day from 00:00 to 20:00 UTC. Eligible users pay an entry fee and are matched into groups of five, one user per country. Each level they pass raises their tournament score. Users can follow their group's and the countries' leaderboards in real time and claim coin rewards after the tournament ends. The service must be fast and secure, and correct under concurrent load.

## 🧩 Domain Rules

Copied from the brief. The numbers are exact.

### User progress

- **U1.** A new user begins with **5,000 coins** at **level 1**.
- **U2.** Every new user is randomly assigned to one of **five countries**: **Turkey, the United States, the United Kingdom, France and Germany**.
- **U3.** A user's country **cannot be changed later**.
- **U4.** User progress (**level, coins, country**) is kept in the **MySQL database**, the main persistent storage.
- **U5.** After completing each level, the user advances to the next level and receives **25 coins**.

### World Cup tournament

- **T1.** The tournament runs **daily from 00:00 to 20:00 (UTC)**. A new one **starts automatically the next day**.
- **T2.** To participate, a user must be **at least level 20** and pay **1,000 coins**.
- **T3.** Each tournament group has **5 users, one from each country**.
- **T4.** A group's competition **begins when five users from different countries are matched**.
- **T5.** Once the group has begun, **each level passed increases the user's score by 1**.
- **T6.** Users compete **within their group until the tournament ends**.
- **T7.** Users can claim rewards **based on their ranking in their group**, **after the tournament ends**.
- **T8.** A user **cannot enter a new tournament** until they have **claimed their last tournament's rewards**.

### Group leaderboard

- **G1.** Every tournament group has its own leaderboard.
- **G2.** It is sorted by score, **highest to lowest**, and shows **user ID, username, country and tournament score**.
- **G3.** Its data must be **real-time**.
- **G4.** The **first-place** user wins **10,000 coins**. The **second-place** user wins **5,000 coins**.

### Country leaderboard

- **C1.** It shows the total score each country's users contribute in a tournament.
- **C2.** A country's tournament score is the **sum of the tournament scores of the users competing for that country** in that tournament.
- **C3.** It is sorted **highest to lowest**.
- **C4.** It shows the **country name and the total tournament score**.
- **C5.** Its data must be **real-time**.

## ✨ Features

### A) User Progress

- **Create user** (CreateUserRequest). Creates a user with 5,000 coins, level 1 and a randomly assigned country (U1, U2). Returns a **unique user ID, level, coins and country**.
- **Update level** (UpdateLevelRequest). The client sends it after each level completion. The server raises the level by 1 and adds 25 coins (U5). If the user is in a tournament group that has begun and the tournament hasn't ended, it also adds 1 to their tournament score (T5). If the user's last group never filled and its results are final, the 1,000-coin fee is refunded first (Open Question 3). Returns the updated progress.
- The server computes the new level, coins and score. The client never sends them.
- Edge cases: unknown user. Level-ups while the user's group is still waiting for players, or after 20:00 UTC (see Open Questions 7 and 8).

### B) World Cup Tournament

- **Tournament lifecycle.** One tournament per UTC day, open from 00:00 to 20:00 UTC. The next one starts automatically the next day (T1). Every time check goes through the injected `Clock`.
- **Enter tournament** (EnterTournamentRequest). Lets a user join the current tournament. It checks:
  - the tournament is currently running;
  - the user is level 20 or higher;
  - the user has at least 1,000 coins;
  - the user has claimed their last tournament's result, for any place in a group that started (Open Question 4).

  A pending refund from the user's last tournament is paid first, and the coins check counts it (Open Question 3).

  On success it takes the 1,000-coin fee and puts the user in a group that has no one yet from their country (T2, T3, T8). It returns the **current group leaderboard**.
- **Group start.** A group begins when it has five users, one from each of the five countries (T4). Scores count only from that moment (T5).
- **Claim reward** (ClaimRewardRequest). Once results are final (20:01 UTC), the user claims the reward for their final rank in their group: 10,000 coins for 1st, 5,000 coins for 2nd (T7, G4). Every place in a started group claims; 3rd to 5th get no coins. A claim also pays a pending refund from an unfilled group (Open Question 3). Returns the **updated progress**. A reward can be claimed at most once.
- **Get group rank** (GetGroupRankRequest). Returns the player's rank in their group for **any** tournament, past ones included.
- Edge cases: entering outside 00:00–20:00 UTC, entering twice, a group that never fills, tied scores, users who place 3rd–5th (see Open Questions).

### C) Group Leaderboard

- **Get group leaderboard** (GetGroupLeaderboardRequest). Returns one tournament group's leaderboard: user ID, username, country and tournament score, sorted highest to lowest (G1, G2).
- It is real-time: every level-up already counted shows up in the next read (G3).

### D) Country Leaderboard

- **Get country leaderboard** (GetCountryLeaderboardRequest). For one tournament, returns each country's total score (the sum of its users' tournament scores, C2) as country name and total score, sorted highest to lowest (C1, C3, C4).
- It is real-time (C5).

## 🔌 API

See `api-contract.md` for every endpoint. This section only lists the flows the API serves.

| Flow | Brief's name | Feature |
| --- | --- | --- |
| Create a user | CreateUserRequest | A |
| Complete a level | UpdateLevelRequest | A |
| Enter today's tournament | EnterTournamentRequest | B |
| Claim a tournament reward | ClaimRewardRequest | B |
| Get a player's rank in a tournament | GetGroupRankRequest | B |
| Get a group's leaderboard | GetGroupLeaderboardRequest | C |
| Get a tournament's country leaderboard | GetCountryLeaderboardRequest | D |
| Check server status | `GET /status` (starter's `StatusController`, unchanged) | — |

## 🗄️ Data

- **MySQL is the record.** User progress (U4), tournaments, groups, group membership, tournament scores and reward claims all live in MySQL.
- Every table is created in `mysql-db-dump.sql`, which is the schema (see Hard Constraints).
- Entities, at the level of the brief:
  - **User**: id, username (see Open Question 1), level, coins, country (fixed for life).
  - **Tournament**: one per UTC day, with its start (00:00 UTC) and end (20:00 UTC).
  - **Group**: belongs to one tournament. Holds up to five users, one per country. Has a start time, set when the fifth user joins.
  - **Participation**: a user in a group, with their tournament score, final rank and whether their reward is claimed.
- Final standings must stay in MySQL after the tournament ends, because GetGroupRank serves any tournament and rewards are claimed later (see Open Question 6).
- Any other data source (e.g. a cache for leaderboards) holds only what can be rebuilt from MySQL (see Open Question 9).

## ⚡ Concurrency & Performance

The brief targets **tens of millions of daily players** and grades "consideration of concurrency and performance issues at high load". Each of these must hold under parallel requests. The mechanism for each is chosen in its phase spec.

- **Update level.** Concurrent level-ups for one user never lose an update: N requests mean exactly +N levels, +25·N coins and, while the group is active, +N score.
- **Enter tournament.**
  - The 1,000-coin fee is taken exactly once, and never leaves the balance negative.
  - A user can't end up in two groups of the same tournament.
  - Two users from the same country who enter at the same instant never land in the same group.
  - A group never has more than five members.
- **Group start.** The group's start time is set exactly once, when the fifth member joins. Level-ups racing with that moment are either counted or not, never half-applied.
- **Claim reward.** A reward is paid at most once, even if claim requests arrive in parallel.
- **Leaderboards.** Real-time reads at high load, with no full-table scan per request. Every column a hot-path query filters, joins or sorts on is indexed.
- **Tournament boundaries.** Behaviour exactly at 00:00 and 20:00 UTC is defined and tested with a fixed `Clock`. Level-ups and entries time out after 10 seconds, so none commits later than 20:00:10. Results are final only after a 1-minute grace period, at 20:01 UTC (Phase 12a).

`TournamentDayLoadIT` proves these bullets under a mixed load of one whole tournament day, and `QueryPlanIT` proves the index use (Phase 14a).

Measured on one M1 laptop (`./mvnw verify -Pload`, Phase 14b), 0 errors: at 50 clients, level-ups 681/s (p95 118 ms), reads p95 under 50 ms, claims p95 81 ms; at 200 clients, level-ups 787/s (p95 521 ms) and entries 415/s (p95 1.0 s), limited by the shared laptop and commit time.

## 🛠️ Tech Stack

- **Java 17**, matching the starter's Dockerfile images (`maven:3.8.8-eclipse-temurin-17`, `eclipse-temurin:17-jre`).
- **Spring Boot 4.2.0** (decided in Phase 01).
- **Maven**, with the wrapper (`./mvnw`).
- **MySQL 8.0.28** (`mysql:8.0.28-oracle`, from the starter's `docker-compose.yml`): the main persistent storage.
- **Docker Compose**: the starter's `app` and `mysqldb` services.
- **Extra data source**: none. MySQL alone serves the leaderboards (see Open Question 9).
- **Tests**: JUnit 5, AssertJ, Mockito. Integration tests use Testcontainers.

## 🚫 Hard Constraints

- All work is done **within the provided Docker project** (the starter's `Dockerfile` and `docker-compose.yml`).
- `controller/StatusController.java` is **never modified** ("It is implemented to check server status. Don't modify this class.").
- Every MySQL table is created in **`mysql-db-dump.sql`**.
- Any data source used alongside MySQL gets **its container image in Docker Compose** and **its initial scripts or queries in the repo**.
- **MySQL is the main persistent storage** for user progress.
- **Spring Boot with Java**.
- A user's country **never changes** after creation.
- **The server is authoritative.** Level, coins, score, rank, rewards and times are computed on the server, never taken from the client.

## 📦 Deliverables

Shared as a **private GitHub repository** with the address given in the brief.

1. **`mysql-db-dump.sql`** with every MySQL table creation query.
2. **Docker images and init scripts for any extra data source**: its container in `docker-compose.yml` and its initial scripts or queries in the repo.
3. **`README.md`** (the brief's `readme.md`), briefly explaining how the implementation is organized and the design choices made to solve problems.
4. **A Postman collection** covering every API endpoint, in the repo.
5. **Unit tests.**

The brief says graders will look at:
- design and code structure;
- readable, clean code;
- concurrency and performance at high load;
- unit tests.

## ❓ Open Questions

Each question lists what the brief leaves undecided, a recommended answer, and the decision taken in a phase spec. All are decided.

1. **Username.** The group leaderboard shows a username (G2), but CreateUserRequest returns only id, level, coins and country, and the brief never says where a username comes from.
   - **Recommended:** CreateUserRequest takes a required, unique `username` from the client, validated for length and characters. The response also returns it.
   - **Decided (Phase 02):** as recommended. 3–20 characters, `^[A-Za-z0-9_]+$`, stored as `users.username VARCHAR(20) NOT NULL UNIQUE`. Unique regardless of case, through MySQL's default collation (Phase 04).
   - **Status:** Decided

2. **Ties in a group.** The brief doesn't say who ranks higher when scores are equal, and that decides who gets the 10,000 and 5,000 coins.
   - **Recommended:** Higher score first. On equal scores, whoever reached that score first ranks higher. This needs the time of each user's last score change. The same order is used for leaderboards, ranks and rewards.
   - **Timestamp decided (Phase 08):** `participations.last_scored_at`, set by the statement that adds each point. Order: score, then `last_scored_at` (earlier first), then join order.
   - **Decided (Phase 09):** as recommended. Applied in SQL, by the `ORDER BY` of the group leaderboard query. Ranks and rewards read their position from the same order.
   - **Status:** Decided

3. **Groups that never fill.** A group that doesn't get all five countries by 20:00 UTC never begins (T4).
   - **Recommended:** Refund the 1,000 coins to every member. Nobody ranks and nobody gets a reward. The participation counts as settled, so it doesn't block the next entry (T8). The refund happens when the tournament closes or on the user's next request.
   - **Rank decided (Phase 11):** a group that never began has no ranks. Asking for one gets `GROUP_NOT_STARTED` (409).
   - **Decided (Phase 12b):** the 1,000-coin fee is refunded to every member, once results are final (20:01 UTC). It is paid on the user's next level-up or entry (Phase 13 adds the claim), not by a scheduled job. A refunded participation is settled.
   - **Status:** Decided

4. **"Claim before re-entry" for users with nothing to claim.** T8 blocks entry until the last rewards are claimed, but 3rd–5th place win nothing.
   - **Recommended:** Only 1st and 2nd place have a claimable reward, and only an unclaimed 1st- or 2nd-place reward blocks entry. 3rd–5th place and unfilled groups don't block.
   - **Decided (Phase 13b):** against the recommendation. Every place in a group that started claims; 3rd to 5th get `200` with no coins. Until then, entry gets `UNCLAIMED_REWARD` (409). Unfilled groups are settled by their refund (Open Question 3) and never block.
   - **Status:** Decided

5. **Entering outside the tournament window.** The brief doesn't say what EnterTournament does between 20:00 and 00:00 UTC.
   - **Recommended:** Reject with a typed error (e.g. `TOURNAMENT_NOT_ACTIVE`, HTTP 409). Entry is allowed until just before 20:00 UTC, even though a late group may not fill (see 3).
   - **Window decided (Phase 06):** half-open, [00:00, 20:00) UTC: open at exactly 00:00:00, closed at exactly 20:00:00.
   - **Decided (Phase 07b):** as recommended. Outside the window, entry gets `TOURNAMENT_NOT_ACTIVE` (409). The window is checked once, before the entry transaction.
   - **Status:** Decided

6. **"Any tournament" in GetGroupRank.** Rank must be available for past tournaments.
   - **Recommended:** Keep every participation and its final score in MySQL for good. A past tournament's rank is computed from MySQL, or stored once when the tournament closes. A cache is never the only copy.
   - **Decided (Phase 11):** participations are kept for good. The rank is computed from the group's five rows on every read, the same way for running and past tournaments.
   - **Status:** Decided

7. **Level-ups before the group begins.** T5 counts levels only "after the group begins".
   - **Recommended:** Level-ups between entering and the fifth member joining raise level and coins (U5) but add no score. The group's start time is the cutoff.
   - **Decided (Phase 08):** as recommended. The scoring statement adds a point only when the group's `started_at` is set.
   - **Status:** Decided

8. **Level-ups after the tournament ends.** After 20:00 UTC, users "compete until the tournament ends" (T6), but the brief doesn't say a level-up stops counting.
   - **Recommended:** Level-ups at or after 20:00 UTC still give level and 25 coins but add no score. Final scores are frozen at 20:00 UTC.
   - **Decided (Phase 08):** as recommended. The same [00:00, 20:00) window as entry, read from the `Clock` when the level-up is processed.
   - **Status:** Decided

9. **Where real-time leaderboards are read from.** The brief welcomes an extra data source "if it helps to have better performance".
   - **Recommended:** MySQL is the record. Redis sorted sets serve group and country leaderboards in real time, with a container and init script added to Docker Compose. If Redis is lost, the leaderboards are rebuilt from MySQL. Before committing to it, compare with a MySQL-only design (indexed queries on a group's five rows, plus a per-country score counter), e.g. via `/research`.
   - **Group leaderboard decided (Phase 09):** MySQL only: an indexed query on the group's five rows, with no cache.
   - **Decided (Phase 10):** no extra data source. Country totals are MySQL counters (`country_scores`), 16 rows per country and tournament, updated in the level-up's transaction and summed on read.
   - **Status:** Decided

10. **Matchmaking order.** The brief says groups form "when five users from different countries are matched" but not how.
    - **Recommended:** A user joins the oldest group of the current tournament that has no one from their country yet. If there is none, a new group is opened. The group begins when its fifth member joins.
    - **Decided (Phase 07a):** as recommended. Same-country entries wait on a per-country lock row, so each one sees every earlier same-country join.
    - **Changed (Phase 14b):** each country's lock row is split into 8 lanes. An entry joins the oldest group without its country in the lane it locks, preferring the lane of the tournament's oldest such group. Uncontended entries all use lane 0, so the order is as above; under load, lanes may open more groups.
    - **Status:** Decided

11. **Concurrency mechanisms.** The brief requires correctness at high load but names no mechanism.
    - **Recommended:**
      - Atomic SQL updates for level, coins and score (e.g. `UPDATE … SET coins = coins + 25`).
      - A conditional atomic update for the entry fee (`… WHERE coins >= 1000`).
      - A row lock or unique constraints for matchmaking: e.g. a unique (group, country) key and a unique (tournament, user) key.
      - A conditional update for claims (`… WHERE claimed = false`).
      - Each choice is recorded in its phase spec and proved with a parallel-request test.
    - **Decided so far:**
      - Level-ups (Phase 05): one atomic `UPDATE … SET level = level + 1, coins = coins + 25`, then a read-back in the same transaction.
      - Tournament rows (Phase 06): insert-if-absent on the unique date (`INSERT … ON DUPLICATE KEY UPDATE`).
      - Matchmaking (Phase 07a): a per-country lock row, then the oldest open group without that country; unique (group, country) and (tournament, user) keys as the safety net. Phase 14b splits the lock row into 8 lanes, taken with `FOR UPDATE SKIP LOCKED`.
      - Entry fee (Phase 07b): user row lock, then `coins = coins - 1000 WHERE coins >= 1000`.
      - Scoring (Phase 08): one atomic `UPDATE … JOIN` that adds the point only when the group has started, in the level-up's transaction (read committed).
      - Country totals (Phase 10): one atomic upsert (`score = score + 1`) on one of 16 counter rows per country, in the level-up's transaction, as its last lock.
      - Refunds (Phase 12b): one multi-table `UPDATE` that adds the fee and sets `refunded_at` only while it is `NULL`, after the user row lock, in the level-up's or entry's transaction.
      - Claims (Phase 13a): user row lock, then one multi-table `UPDATE` that adds the reward and sets `reward_claimed_at` only while it is `NULL`.
    - **Status:** Decided

12. **Entering the same tournament twice.**
    - **Recommended:** A user can be in at most one group per tournament, enforced with a unique key. A second entry is rejected with a typed error (e.g. `ALREADY_ENTERED`, HTTP 409) and no fee is taken.
    - **Decided (Phase 07b):** as recommended. The user row is locked first, so parallel duplicates also get `ALREADY_ENTERED`; `uk_participations_tournament_user` is the safety net.
    - **Status:** Decided

13. **How a tournament is created.** "A new one starts automatically the next day" (T1), but not how.
    - **Recommended:** Derive the current tournament from the UTC date via the injected `Clock`. The tournament row is created on demand (insert-if-absent on a unique date column). No scheduler is needed to open it, which avoids races at midnight. A scheduled job may still settle the tournament that just closed (see 3).
    - **Decided (Phase 06):** as recommended. The first call during the window creates the day's row; outside the window nothing is created. No scheduler.
    - **Status:** Decided

14. **How requests name a tournament and a group.** GetGroupRank, GetGroupLeaderboard and GetCountryLeaderboard all target "a tournament" or "a tournament group".
    - **Recommended:** Tournaments and groups are named by their server-assigned ids. GetGroupRank takes a user id and a tournament id. The EnterTournament response includes the tournament id and group id so the client can follow up.
    - **Decided (Phase 09):** as recommended.
    - **Status:** Decided

15. **The country leaderboard's scope and empty countries.** It is "for a tournament", but the brief doesn't say if it covers all groups or only started ones.
    - **Recommended:** Sum the scores of users in every started group of that tournament. Always list all five countries, with 0 for a country with no score.
    - **Decided (Phase 10):** as recommended. Countries with equal totals follow the `Country` enum's order.
    - **Status:** Decided

16. **User ID format.** The brief only says "unique user ID".
    - **Recommended:** A database-generated `BIGINT` auto-increment id, exposed as a number.
    - **Decided (Phase 02):** as recommended. `users.id BIGINT AUTO_INCREMENT`, mapped with JPA `GenerationType.IDENTITY`.
    - **Status:** Decided

17. **Authentication.** The brief asks for a "fast and secure" API, but there are no logins or tokens.
    - **Recommended:** No authentication. The user id is in the request path, and the README states this as an assumption. "Secure" here means strict input validation, the server being authoritative, and no internal details in error responses.
    - **Decided (Phase 15):** as recommended. Token authentication stays in `todo.md` § Deferred.
    - **Status:** Decided

18. **Duplicate UpdateLevel requests.** A client retry after a network timeout would count twice.
    - **Recommended:** Every UpdateLevel call is one level completed. No idempotency key, documented in the README as an assumption.
    - **Decided (Phase 05):** as recommended. The idempotency key stays in `todo.md` § Deferred.
    - **Status:** Decided

19. **What "real-time" means.** It could mean pushing updates to clients or just always-fresh reads.
    - **Recommended:** Pull over REST: every leaderboard read reflects all level-ups committed before it, with no stale snapshot. No WebSocket or push.
    - **Decided (Phase 09):** as recommended.
    - **Status:** Decided

## 🙅 Non-goals

- A game client, UI or admin panel.
- Changing a user's country, or deleting users.
- Purchases, payments or any other way to get coins beyond levels and tournament rewards.
- Tournament types other than the daily World Cup, or rewards beyond 1st and 2nd place.
- Changing `StatusController` or the `/status` endpoint.
