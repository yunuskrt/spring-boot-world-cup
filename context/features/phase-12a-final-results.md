# Phase 12a — Final Results

## Status

Complete

## Goals

Open Questions 1 and 2 below were settled on 2026-12-13: 1 as recommended, 2 against the recommendation (no clock offset). The Goals follow them.

- **`tournament/TournamentSchedule.java`:** add `static boolean areResultsFinal(Instant now, Instant endsAt, Duration grace)`: true from `endsAt + grace` on.
- **`config/TournamentProperties.java`:** `@ConfigurationProperties("worldcup.tournament")`, `@Validated` record with `Duration resultsGrace`, default `PT1M`. Startup fails unless it is longer than the write timeout below.
- **`common/TransactionTimeouts.java`:** `WRITE_SECONDS = 10`, used as `@Transactional(timeout = …)` on `UserService.levelUp` and `EntryRegistrar.register`.
- **`tournament/group/TournamentGroupRepository.java`:** `markStarted` only starts a group while `now` is before its tournament's `ends_at`. A group whose fifth member joins at or after 20:00 never starts.
- **`context/api-contract.md`:**
  - Conventions: results are final at 20:00 UTC plus the grace period (1 minute). Nothing reads final results before then.
  - Endpoint 3: a group whose fifth member joins at or after 20:00 UTC never starts.
- **`context/project-overview.md`:** the Concurrency section's "Tournament boundaries" bullet names the grace period and the write timeout.
- **`context/docs/manual-api-testing.md`:** the Time section says results are final at 20:01 UTC (23:01 Turkey time), and that no clock offset is planned: after-20:00 checks run by hand only after that time.
- **Tests:**
  - `tournament/TournamentScheduleTest.java` (pure): `areResultsFinal` before the end, at the end, one nanosecond before `endsAt + grace`, exactly at it, and after.
  - `config/TournamentPropertiesTest.java`: a grace of 10 seconds or less fails validation; 11 seconds and the default pass.
  - `tournament/group/MatchmakerIT.java`: in a tournament whose `ends_at` has passed, a fifth member joins but the group stays unstarted, and the rank endpoint answers `GROUP_NOT_STARTED`.
  - `user/LevelUpIT.java`: a level-up blocked on the user's row longer than the write timeout fails, and changes nothing.

## Why a grace period

Every time check reads the `Clock` once, at the start of the request. The transaction commits later.

- A level-up that read 19:59:59.999 can commit its point at 20:00:00.050.
- An entry that passed the window check at 19:59:59.999 can join a group at 20:00:00.050, and even make it the fifth member.

Anything that treats results as final (refunds in Phase 12b, claims in Phase 13) must start only after every such transaction has finished. Otherwise a reward could be paid on a rank that changes a moment later, and paid twice.

- **The write timeout bounds the late commits.** `levelUp` and `register` roll back if they run longer than 10 seconds, so no transaction that read the clock before 20:00 can commit after 20:00:10.
- **The grace period waits them out.** Results are final at 20:01:00. The 50 seconds in between also cover small clock differences between app instances.
- **Scoring doesn't change.** A point committed at 20:00:00.050 counts: it was earned before 20:00. The leaderboards and ranks show it, and they stop changing well before 20:01.
- **A group can't start after the end.** Without this rule, a group could start at 20:00:00.050, score nothing, and still pay 10,000 coins to the member who joined first.

## Open Questions

Settled on 2026-12-13.

1. **When results become final** (the late commits above).
   - **Options:**
     - (a) A grace period: final at 20:00 + 1 minute, with a 10-second timeout on the write transactions.
     - (b) A lock: every scoring level-up reads the tournament row with a shared lock, and finishing takes an exclusive lock and sets a flag. Exact, with no waiting period.
     - (c) Nothing: final at 20:00 exactly.
   - **Recommended:** (a). It is simple, and the timeout makes the bound provable. (b) is exact, but every scoring level-up of the day takes a lock on the same row, and the lock order has to be checked against every other writer. (c) can pay a reward twice, as above.
   - **Decided: (a).** Final at 20:00 + 1 minute, with a 10-second timeout on level-ups and entries.
   - **Status:** Decided

2. **A way to move the clock for local runs.**
   - **Options:**
     - (a) `WORLDCUP_CLOCK_OFFSET`, default zero, read at startup.
     - (b) Nothing: after-20:00 behaviour is tested only by automated tests, or by hand after 23:00 Turkey time.
   - **Recommended:** (a). Phases 12b, 13 and 15 all need the time past 20:00 to be checked by hand, and the Postman collection should run at any hour. It is one property, off by default.
   - **Decided: (b), against the recommendation.** No clock offset. After-20:00 behaviour is proven by the automated tests, and checked by hand only after 23:01 Turkey time.
   - **Status:** Decided

## Out of Scope

- Refunds for groups that never filled: Phase 12b.
- Storing final ranks. Phase 11 computes them on every read, and once results are final they no longer change.
- Claims: Phase 13 uses `areResultsFinal` to decide when a claim may run.
- A clock offset for local runs: decided against (Open Question 2).

## Notes

- Scope: when results become final, the bound on late writes, and groups that can't start after the end. No schema change, no new endpoint.
- Depends on: Phase 06 (`TournamentSchedule`), Phase 07a (`markStarted`), Phase 07b (`EntryRegistrar`), Phase 05 (`UserService.levelUp`).
- Constraints:
  - `TournamentSchedule` stays pure.
  - Every time check still reads the injected `Clock`.
  - Configuration is validated at startup (`@ConfigurationProperties` + `@Validated`).
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included.
  - The 20:00 boundary can't be hit on purpose by hand, so the automated tests are the proof. On a fresh stack, the Phase 07 to 11 sections of `context/docs/manual-api-testing.md` still pass.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - The commit bound is about 11 s, not exactly 10 s. Spring sets each statement's timeout to the remaining time rounded up to whole seconds, and doesn't time the commit itself. The 1-minute grace still covers it.
  - A timed-out level-up or entry answers 500 `INTERNAL_ERROR` (a JDBC query timeout). No new error code: it only happens when a row lock is held for 10 s.
  - `MatchmakerIT` checks `GROUP_NOT_STARTED` through `GroupRankService`, not over HTTP: it has no web server. `GroupRankControllerTest` already maps the code to 409.
  - Added `MatchmakerIT` case: a group filled 1 µs before `ends_at` still starts.
  - `GroupRankIT.aPastTournamentKeepsItsOwnRank` filled yesterday's group after its end, so the new rule kept it unstarted. The test now sets its `started_at` to 08:00 of that day.
  - The 10-second bound holds for level-ups only. An entry checks the window before its transaction, so a connection wait isn't timed. It is harmless: `markStarted` reads its own clock, so a late entry can't start a group or change a rank.

## History
