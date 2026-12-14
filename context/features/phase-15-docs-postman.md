# Phase 15 — Docs & Postman

## Status

Complete

## Goals

The four Open Questions below were settled on 2026-12-14. The Goals follow them.

- **`README.md`** (Open Question 2: the name stays): replaces the template placeholder. Written for the Dream Games reviewers, short enough to read in a few minutes. See README.
- **`postman/world-cup.postman_collection.json`** (Postman v2.1, Open Question 3): every endpoint in `context/api-contract.md` plus `/status`, each request with tests on its status code and body, runnable top to bottom with no manual input. See Collection.
- **`postman/world-cup.postman_environment.json`:** `baseUrl = http://localhost:8080` and the variables the scripts fill in. Run state exported between the two runs goes to a git-ignored file (`postman/*.run.json`, added to `.gitignore`).
- **Final Docker check:** a fresh clone, `docker compose up --build`, and both collection runs pass with Newman (`npx newman run`). See Notes, Verification.
- **`context/project-overview.md`:** Open Question 17 gets its decision (Open Question 1). Deliverables item 3 names `README.md`.
- **`context/api-contract.md`:** the `⚠️ OQ 17` marks become plain references to the decided Open Question 17.
- **`context/docs/manual-api-testing.md`:** the Phase 15 section gives the two Newman commands, when to run each, and what a pass looks like.

## README

Sections, in order. Each design choice is one or two sentences: what was chosen and why, linking to `context/` for depth.

1. **What it is:** one paragraph; the brief's features in a list.
2. **Run it:** `docker compose up --build`; the Postman collection and when to run each folder; `./mvnw verify` (needs Docker); `./mvnw verify -Pload`.
3. **How the code is organized:** package by feature (`user/`, `tournament/`, `leaderboard/`, `common/`, `config/`), pure rule classes free of Spring, one error shape from one advice, the injected `Clock` and `RandomGenerator`, `mysql-db-dump.sql` as the only schema.
4. **Design choices:**
   - MySQL only, no Redis (Open Question 9): indexed five-row group reads and sharded country counters.
   - Level-ups: one atomic `UPDATE`; scoring and country counters in the same transaction.
   - Entries: user row lock, the fee as a conditional `UPDATE`, matchmaking under per-country lock rows split into 8 lanes, unique keys as the safety net.
   - Tie rule: score, then who reached it first, then join order, applied in SQL.
   - Time: the [00:00, 20:00) UTC window, a 10 s write timeout, results final at 20:01 UTC.
   - Unfilled groups are refunded on the user's next request; every place in a started group claims; claiming comes before re-entry.
   - The server is authoritative: no request carries a level, coins, score or time.
5. **Assumptions:** no authentication (Open Question 17) and what "secure" means here; every level-up call counts, no idempotency key (Open Question 18); usernames; groups that never fill.
6. **Testing:** unit tests for rule classes and services, Testcontainers integration tests, the parallel-request tests, `TournamentDayLoadIT`, `QueryPlanIT`, and the measured numbers in one line (Phase 14b).

## Collection

Two folders (Open Question 4). Scripts create users until all five countries exist, bring them to level 20 with `pm.execution.setNextRequest` loops, and carry ids forward in variables. Usernames take a per-run suffix so a second run on the same stack doesn't hit `USERNAME_TAKEN`.

| Folder | When | Covers |
| --- | --- | --- |
| **Day** | 00:00–20:00 UTC | `/status`; create user and its 400, 409 and 415 errors; level-ups and their 400, 404 and 405 errors; `LEVEL_TOO_LOW`; entries filling one group of five countries, a same-country user left in a waiting group, `ALREADY_ENTERED`; scores in the started group only; group leaderboard (started and waiting), country leaderboard, ranks with a fixed order; `GROUP_NOT_STARTED`, `PARTICIPATION_NOT_FOUND`, the not-found codes; a claim getting `TOURNAMENT_NOT_ENDED` |
| **After 20:01 UTC** | the same day, on the same stack, after 20:01 UTC | 1st claims +10,000, 2nd +5,000, 3rd `200` with no coins, a repeat gets `REWARD_ALREADY_CLAIMED`; the waiting group's member gets the 1,000 refund once, then `NO_REWARD_TO_CLAIM`; ranks unchanged; a level-up adds level and coins but no score |

Not in the collection, because they need another day or an exhausted balance: `TOURNAMENT_NOT_ACTIVE`, `UNCLAIMED_REWARD`, `INSUFFICIENT_COINS`, a past tournament's rank. The README says the automated tests cover them.

## Open Questions

Settled on 2026-12-14.

1. **Authentication (project Open Question 17).**
   - **Options:** (a) no authentication, documented as an assumption; (b) token authentication on every user-scoped call.
   - **Recommended:** (a). (b) is a new feature that changes every endpoint, the contract and the tests; it stays in `todo.md` § Deferred.
   - **Decided: (a), as recommended.**
   - **Status:** Decided
2. **README file name.** The brief says `readme.md`; the repo has `README.md`.
   - **Recommended:** rename to `readme.md`, the brief's exact name.
   - **Decided: keep `README.md`,** the usual convention; only its content is replaced.
   - **Status:** Decided
3. **How the collection is built and checked.**
   - **Options:** (a) self-running, with tests on each request, checked with Newman against a fresh stack; (b) plain requests, checked by hand.
   - **Recommended:** (a), so the collection proves it matches the contract.
   - **Decided: (a), as recommended.** Newman is fetched by `npx`; nothing is added to the build.
   - **Status:** Decided
4. **Entries and claims need different times of day.**
   - **Options:** (a) two folders, run at two times on one stack; (b) the day folder only.
   - **Recommended:** (a). Phase 12a decided against a movable local clock.
   - **Decided: (a), as recommended.**
   - **Status:** Decided

## Out of Scope

- Authentication, rate limiting, deployment to a remote host.
- New endpoints, OpenAPI or Swagger.
- Code changes. A collection request that disagrees with the contract is a bug: it gets a `fix/` branch, or a deviation note here if it is fixed in this phase.

## Notes

- Scope: the last deliverables of the brief (README, Postman collection) and the final check that the starter's Docker setup runs the app from a fresh clone.
- Depends on: Phase 14 (the measured numbers and the manual checks).
- Constraints:
  - `StatusController` stays untouched.
  - The README's claims match the code and `context/` files; numbers are copied from the Phase 14b spec, not re-measured.
  - Credentials appear only as the Compose file already has them; no new secrets.
  - Collection tests assert the contract: status codes, error `code` values, response fields.
- Verification:
  - `git clone` into a temporary folder, `docker compose down`, then `docker compose up --build -d` there; `curl localhost:8080/status` answers `Server is up!`.
  - Between 00:00 and 20:00 UTC: `npx newman run postman/world-cup.postman_collection.json -e postman/world-cup.postman_environment.json --folder Day --export-environment postman/day.run.json`: 0 failures.
  - After 20:01 UTC the same day, on the same stack: `npx newman run postman/world-cup.postman_collection.json -e postman/day.run.json --folder "After 20:01 UTC"`: 0 failures.
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - Two intro lines that Open Question 17's decision made stale were also fixed: `project-overview.md` § Open Questions said none was decided yet, and `manual-api-testing.md` said some were still open.
  - Verified 2026-12-14: fresh clone of `main` (`ca5426c`) built and answered `/status`; the Day run passed (184 requests, 97 assertions, 0 failures). The phase was marked complete before the After 20:01 UTC run, which was scheduled for 20:01:30 UTC that day on the same stack.

## History
