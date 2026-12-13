# Phase 14b — Load Measurement & Tuning Decisions

## Status

Not Started

## Goals

Both Open Questions below were settled on 2026-12-13, as recommended. The Goals follow them.

- **`src/test/java/com/dreamgames/backendengineeringcasestudy/load/LoadMeasurementIT.java`**, tagged `@Tag("load")` (Open Question 1): drives the running app over HTTP with a fixed number of concurrent clients for a fixed time per scenario, and prints one table per scenario: requests, errors, throughput, and p50 / p95 / p99 latency.
- **`pom.xml`:** failsafe leaves out the `load` tag by default, so `./mvnw verify` stays as fast as today; a `load` profile runs only it: `./mvnw verify -Pload`.
- **Scenarios** (each run at 50 and 200 concurrent clients):
  1. level-ups by users in started groups (scoring and country counters);
  2. entries, users spread over five countries;
  3. entries, one country running far ahead (the open-group scan from Phase 07a's review);
  4. group leaderboard, country leaderboard and rank reads, mixed with scenario 1;
  5. claims and next-day entries, after a settable clock moves past 20:01.
- **Results** recorded in this spec's Notes, under **Measured results**: machine, Docker resources, pool sizes, and the scenario tables.
- **Decisions** recorded beside the results, one per item left to Phase 14 by earlier specs (see Decisions). A change is made only when a scenario misses the target (Open Question 2), and each one gets its own test and a deviation note here.
- **`context/project-overview.md`:** the Tech Stack or Concurrency & Performance section states the measured numbers in one line, for the README (Phase 15) to cite.

## Decisions

Each starts as "not needed", and changes only if the numbers say so.

| Item | Left by | Measured by | Change if needed | Outcome |
| --- | --- | --- | --- | --- |
| Cache today's tournament in memory | Phase 06 | scenario 2 | an in-process cache keyed by UTC date | not needed |
| Cache the country leaderboard | Phase 10 | scenario 4 | a short-lived in-process cache of the five totals | not added: queueing, not slow |
| One lock row per country serializes its entries | Phase 07a | scenarios 2 and 3 | split each country's lock row | changed: 8 lanes |
| Open-group scan when one country runs ahead | Phase 07a review | scenario 3 | track open groups per country | not changed: +2.4 ms |
| HikariCP pool size and Tomcat threads | — | every scenario | set them in `application.properties`, with the reason | pool 30, RC, local session state; Tomcat 200 |

## Open Questions

Settled on 2026-12-13.

1. **What drives the load.**
   - **Options:** (a) an opt-in JUnit test (`@Tag("load")`) against the app and Testcontainers MySQL; (b) an external tool such as k6, in its own Compose service; (c) shell loops with `curl` and `xargs -P`.
   - **Recommended:** (a). It reuses the test setup, the settable clock and the fixtures from 14a, adds no tool or container, and anyone with Docker can rerun it. The numbers are laptop numbers either way; (b) adds a dependency to keep, and (c) measures `curl` start-up more than the app.
   - **Decided: (a), as recommended.**
   - **Status:** Decided
2. **The target, and what a miss means.** The brief names no numbers.
   - **Recommended:** at 200 concurrent clients, no errors and p95 under 100 ms for reads and under 250 ms for writes. A scenario that misses gets the change in Decisions within this spec; one that passes records "not needed" with its numbers.
   - **Decided: as recommended.** 200 concurrent clients, no errors, p95 under 100 ms for reads and under 250 ms for writes.
   - **Status:** Decided

## Out of Scope

- Production-scale benchmarks, distributed load or a load-testing service.
- Redis or any other data source: Open Question 9 decided MySQL only. A cache here is in-process and holds only what MySQL can rebuild.
- Correctness under load: Phase 14a.

## Notes

- Scope: numbers for the busy paths, and a recorded decision for every item earlier phases left to "Phase 14 measures it".
- Depends on: Phase 14a (`Concurrently`, `SettableClock`, the load fixtures).
- Constraints:
  - `./mvnw verify` doesn't run the load test, and gets no slower.
  - Any cache holds only what MySQL can rebuild, and is never read inside a write's transaction for a decision that must be exact (fees, claims, refunds).
  - A tuned value (pool size, thread count, cache lifetime) is recorded here with the measurement behind it.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, without the load test.
  - `./mvnw verify -Pload` runs every scenario and prints its table; the tables are copied into Measured results.
  - Every row of Decisions has an outcome and the numbers behind it.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Measured results** (2026-12-13, final configuration, `./mvnw verify -Pload`):
  - Machine: Apple M1, 8 cores (4 performance, 4 efficiency), 16 GB RAM. Docker: 8 CPUs, about 7.7 GB. JVM heap 4,096 MB.
  - Pools: HikariCP 30 connections, Tomcat 200 threads (the default). App, MySQL (`mysql:8.0.28-oracle`, native arm64) and the load driver share the laptop; load average reached about 15 on 8 cores.
  - Driver: closed loop over HTTP/1.1, 2 s warm-up, then 10 s measured. Every scenario had 0 errors.
  - Unloaded costs, one client: level-up 7.8 ms, entry 13 ms, entry with a 2,000-group backlog 15.5 ms, reads about 3 ms. `GET /status` alone reaches 15,000 req/s at 200 clients, so the driver is not the limit.
  - Runs differ by up to ±30% on this laptop.

  | Scenario | Clients | Operation | Requests | Per second | p50 ms | p95 ms | p99 ms | Target |
  | --- | --- | --- | --- | --- | --- | --- | --- | --- |
  | 1 | 50 | level-up | 6,806 | 681 | 65.2 | 117.7 | 237.9 | met |
  | 1 | 200 | level-up | 7,865 | 787 | 218.4 | 520.8 | 695.1 | missed |
  | 2 | 50 | entry | 3,125 | 313 | 146.8 | 272.6 | 456.6 | missed |
  | 2 | 200 | entry | 4,150 | 415 | 396.4 | 1,039.1 | 1,470.3 | missed |
  | 3 | 50 | entry | 2,573 | 257 | 145.8 | 494.6 | 626.0 | missed |
  | 3 | 200 | entry | 2,352 | 235 | 751.6 | 1,770.2 | 2,277.9 | missed |
  | 4 | 50 | country leaderboard | 3,750 | 375 | 25.9 | 39.6 | 68.0 | met |
  | 4 | 50 | group leaderboard | 3,698 | 370 | 29.6 | 45.1 | 64.6 | met |
  | 4 | 50 | level-up | 3,748 | 375 | 37.4 | 57.8 | 114.8 | met |
  | 4 | 50 | rank | 3,753 | 375 | 31.7 | 48.1 | 81.3 | met |
  | 4 | 200 | country leaderboard | 4,203 | 420 | 108.5 | 185.0 | 370.0 | missed |
  | 4 | 200 | group leaderboard | 4,094 | 409 | 111.8 | 177.6 | 293.7 | missed |
  | 4 | 200 | level-up | 3,958 | 396 | 118.8 | 184.1 | 394.3 | met |
  | 4 | 200 | rank | 4,181 | 418 | 114.4 | 178.2 | 368.2 | missed |
  | 5 | 50 | claim | 3,086 | 309 | 40.8 | 81.0 | 118.0 | met |
  | 5 | 50 | entry | 3,088 | 309 | 108.1 | 181.2 | 262.8 | met |
  | 5 | 200 | claim | 3,234 | 323 | 144.5 | 429.0 | 657.4 | missed |
  | 5 | 200 | entry | 3,234 | 323 | 372.5 | 830.2 | 1,085.0 | missed |

  - Before the tuning, at 200 clients: level-ups 520/s (p95 500 ms), entries 249/s, Turkey-ahead entries 111/s, reads p95 about 300 ms.
  - Why 200 clients miss: the laptop is saturated (app, MySQL and 200 driver threads on 8 cores), each write waits on its COMMIT (about 11 ms server-side), and entries also queue on group rows and each lane's `NEW_GROUP` lock. Reads have equal p95 whatever they read, so they queue for CPU rather than run slow. At 50 clients every read, level-up and claim meets the target, and so do next-day entries (scenario 5).
- **Decisions outcomes:**
  - Cache today's tournament: **not needed.** It is one const read on `uk_tournaments_date`, outside the entry transaction; entry time goes to the matchmaking locks.
  - Cache the country leaderboard: **not added.** At 200 clients its p95 (185 ms) matches the group leaderboard (178 ms) and rank (178 ms), which have no counters to sum: the time is queueing, which a cache would not remove.
  - One lock row per country: **changed** to 8 matchmaking lanes per country (deviation below). Turkey-ahead entries went from 121/s to about 260/s, five-country entries from 272/s to 250–480/s. 16 and 32 lanes measured about 290/s, no better than 8.
  - Open-group scan when one country runs ahead: **not changed.** A 2,000-group backlog adds about 2.4 ms per entry (13.1 → 15.5 ms unloaded); it is not the limit.
  - HikariCP and Tomcat: **pool 30**, from a sweep of level-ups at 200 clients (10 / 30 / 60 connections: 432 / 596 / 615 per second); 30 gets nearly all of it with half the MySQL connections. Pool default READ COMMITTED and `useLocalSessionState=true` drop 5 of about 12 statements per level-up (session plumbing): level-ups 520/s → 982/s, p95 500 → 337 ms. **Tomcat stays at 200**: `/status` reaches 15,000 req/s with it.
- **Deviations recorded during implementation:**
  - Testcontainers image: `mysql:8.0.28` → `mysql:8.0.28-oracle`, the Compose image. The first is amd64-only and ran emulated on the M1 (level-up p50 120 ms at 50 clients).
  - `LoadMeasurementIT` reads its client counts from `-Dload.clients` (default `50,200`), for quicker single-level reruns.
  - `support/BatchInsert` added: multi-row INSERTs of 2,000 rows, shared by `QueryPlanIT` and `LoadMeasurementIT`.
  - Matchmaking lanes (user's choice: redesign inside 14b). `matchmaking_locks` is keyed `(name, lane)`, 8 lanes for each country and `NEW_GROUP`; `tournament_groups` gains `lane` and `idx_tournament_groups_lane`. An entry reads the lane of the oldest open group lacking its country without locks, takes that lane's country row with `SKIP LOCKED`, else any free lane, else waits for the preferred one. Inside the lane it joins the oldest group without its country, or opens one under that lane's `NEW_GROUP` row.
  - Open Question 10 changes with it: the oldest group in the lane taken, not the oldest in the tournament. Uncontended entries all use lane 0, as before; under contention a lane's groups that hold a country are always its oldest, an unbroken run by id.
  - `MatchmakerIT` and `EnterTournamentIT` no longer assert exact packing (10 groups for 50 parallel entries): lanes may open more. They assert well-formed groups and oldest-first per lane. Three lane tests and a check that the dump seeds lanes 0–7 for every lock name added; `MatchmakerTest` rewritten for lanes. `BatchInsertTest` covers the 2,000-row statement boundary.
  - `QueryPlanIT` checks the lane query on `idx_tournament_groups_lane` and the unlocked hint on `idx_tournament_groups_open`.
  - The group leaderboard and rank reads now ask for REPEATABLE READ: with the pool default at READ COMMITTED, `startedAt` and the entries could come from two snapshots.
  - The three connection settings above are in `application.properties`, with their numbers in a comment.
  - Targets at 200 clients are missed and recorded, not fixed (user's choice: keep lanes, record). The causes are above; at 50 clients reads, level-ups, claims and next-day entries meet them.

## History
