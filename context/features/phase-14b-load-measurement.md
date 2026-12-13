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

| Item | Left by | Measured by | Change if needed |
| --- | --- | --- | --- |
| Cache today's tournament in memory | Phase 06 | scenario 2 | an in-process cache keyed by UTC date |
| Cache the country leaderboard | Phase 10 | scenario 4 | a short-lived in-process cache of the five totals |
| One lock row per country serializes its entries | Phase 07a | scenarios 2 and 3 | split each country's lock row |
| Open-group scan when one country runs ahead | Phase 07a review | scenario 3 | track open groups per country |
| HikariCP pool size and Tomcat threads | — | every scenario | set them in `application.properties`, with the reason |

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

## History
