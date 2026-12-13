# Phase 14a — Mixed-Load Invariants & Query Plans

## Status

Not Started

## Goals

Both Open Questions below were settled on 2026-12-13, as recommended. The Goals follow them.

- **`src/test/java/com/dreamgames/backendengineeringcasestudy/support/Concurrently.java`:** one shared helper: `static <T> List<T> run(List<Callable<T>> calls)`. It starts every call together behind a `CountDownLatch`, waits at most 30 seconds, returns the results in call order, and rethrows the first failure. Pool size is the number of calls, capped at 64.
- **`src/test/java/com/dreamgames/backendengineeringcasestudy/support/SettableClock.java`** and **`SettableClockConfiguration.java`:** a `Clock` that a test moves forward (`set(Instant)`), registered as the `@Primary` `Clock` bean, for one test that runs a whole tournament day (Open Question 2). Production code is unchanged: it already reads the injected `Clock`.
- **Existing ITs move to `Concurrently`** (Open Question 1): the private `runInParallel` / `joinInParallel` / `claimAndEnterTogether` copies in `LevelUpIT`, `CreateUserIT`, `TournamentServiceIT`, `MatchmakerIT`, `EnterTournamentIT`, `TournamentScoringIT`, `GroupLeaderboardIT`, `CountryLeaderboardIT`, `FeeRefundIT`, `RewardClaimIT` and `UnclaimedRewardIT`. Each test keeps its name and its assertions.
- **`src/test/java/com/dreamgames/backendengineeringcasestudy/load/TournamentDayLoadIT.java`:** one tournament day, from the first entry to the next day's entries, with every stage in parallel over HTTP. See Load day and Invariants.
- **`src/test/java/com/dreamgames/backendengineeringcasestudy/load/QueryPlanIT.java`:** fills MySQL with enough rows that a full scan would show, runs `EXPLAIN` on every hot-path statement, and asserts the planned access. See Query plans.
- **`context/docs/manual-api-testing.md`:** the Phase 14 section names `TournamentDayLoadIT` and `QueryPlanIT` as the proof; the manual `xargs -P` table stays as the by-hand version.
- **`context/project-overview.md`:** Concurrency & Performance ends with one line naming the two tests that prove its bullets under a mixed load.

## Load day

Fixed seed (`RandomGenerator`), fixed user set, so a failure replays the same way.

| Stage | Clock | In parallel |
| --- | --- | --- |
| Setup | — | 120 users at level 20 with 5,000 coins, countries uneven (Turkey 30, US 28, UK 25, France 22, Germany 15), so some groups never fill |
| 1. Entries | 10:15 UTC | every user enters once, and 20 of them twice more |
| 2. Play | 10:20 UTC | 1,200 level-ups spread over the users, mixed with 300 group leaderboard, 150 country leaderboard and 150 rank reads |
| 3. After the end | 20:00:30 UTC | 240 level-ups (level and coins only) |
| 4. Results | 20:01 UTC | every member of a started group claims, half of them twice; every member of an unfilled group levels up once (the refund); 200 reads |
| 5. Next day | 00:00:05 UTC, next day | every user enters, mixed with the claims nobody made in stage 4 (a fixed 10% of claimers held back) |

The counts are constants at the top of the test. The test must finish in under 60 seconds on the Testcontainers MySQL; lower the counts, not the invariants, if it doesn't.

## Invariants

Checked from MySQL after the last stage, against the counts of successful responses the test collected.

- **No server error.** Every response is one of the codes the stage allows (`200`, `201`, `409` with a named code, `422`). Never `500`: no deadlock, lock wait timeout or transaction timeout under the mix.
- **Coins add up, per user.** `coins = 5,000 + 25 × level-ups − 1,000 × entries charged + 1,000 × refunds + rewards paid`, each term counted from that user's successful responses.
- **Levels add up.** `level = 20 + level-ups`.
- **Groups.** At most 5 members, never two of one country, `member_count` equals the participation rows, `started_at` set exactly when there are 5.
- **One entry per tournament.** Duplicate entries all got `ALREADY_ENTERED`.
- **Scores.** A member of an unstarted group has score 0. No score exceeds that user's level-ups in stage 2. Stage 3 changed no score.
- **Country totals.** Each country's total (sum of its shards) equals the sum of its members' scores.
- **Rewards.** In each started group, every claimed result has `reward_claimed_at` set, one claim paid 10,000 and one 5,000 (1st and 2nd by the tie rule), and every repeat claim got `REWARD_ALREADY_CLAIMED`.
- **Refunds.** Every member of an unfilled group has `refunded_at` set and got 1,000 back exactly once.
- **Re-entry.** In stage 5, a user whose result was still unclaimed when their entry ran got `UNCLAIMED_REWARD` and paid nothing; every `201` belongs to a user whose result was claimed, or whose group never started.

## Query plans

Data: 20,000 users, 2 tournaments, 4,000 groups, 20,000 participations, country shards, inserted in batches by the test.

| Statement (repository) | Expect |
| --- | --- |
| Group leaderboard (`findGroupEntries`) | `participations` through `uk_participations_group_country`, `users` through `PRIMARY` |
| Last entry (`findLatestParticipationId`, `findLastEntry`) | `participations` through `idx_participations_user`, 1 row |
| Already entered (`existsByTournamentIdAndUserId`) | `uk_participations_tournament_user` |
| Scoring (`addPoint`), refund, claim | each table through its `PRIMARY` or a named key, never `ALL` |
| Country point (`CountryScoreRepository.addPoint`), totals (`findTotals`) | `participations` by key; `country_scores` through `PRIMARY` |
| Open group (`findOpenGroupWithout`) | `tournament_groups` through `idx_tournament_groups_open`; the `NOT EXISTS` through `uk_participations_group_country` |
| Tournament by date | `uk_tournaments_date` |

- The test asserts `type` is never `ALL` and `key` is the one named, for `users`, `participations`, `tournament_groups` and `country_scores`. Small fixed tables (`matchmaking_locks`) are exempt.
- The SQL in the test mirrors each repository statement. A comment on each says which method it mirrors; a change to a hot-path query updates both, in the same commit.

## Open Questions

Settled on 2026-12-13.

1. **Move the existing ITs to the shared helper.** Eleven ITs each carry their own copy of the parallel runner.
   - **Options:** (a) only the new tests use `Concurrently`; (b) every IT moves to it, assertions unchanged.
   - **Recommended:** (b). Phase 14 is the test phase, the duplicated code is what a reader of the tests sees first, and the 13b review left it for here. The risk is low: each test still proves its own invariant, and the suite says whether it does.
   - **Decided: (b), as recommended.**
   - **Status:** Decided
2. **How the load test crosses 20:00 and midnight.**
   - **Options:** (a) a settable test clock: one test runs the whole day in order; (b) the fixed clock, with yesterday's tournament and its results inserted by SQL, as `RewardClaimIT` does.
   - **Recommended:** (a). Only (a) runs real entries, scoring, the 20:00 cutoff, refunds, claims and the next entry as one story, so the invariants span every rule. (b) skips the parts that make the numbers.
   - **Decided: (a), as recommended.**
   - **Status:** Decided

## Out of Scope

- Measuring throughput and latency, and the caches or lock changes that numbers might call for: Phase 14b.
- Any change to production code. If a test here fails, the fix gets its own spec in `context/fixes/`.

## Notes

- Scope: correctness under a mixed load, and index use on every hot path. Both run in `./mvnw verify`.
- Depends on: Phases 05 to 13 (every write path), and the `DatabaseCleaner` / Testcontainers setup.
- Constraints:
  - Tests read time only from the injected `Clock`; `SettableClock` is the only clock that moves.
  - Test SQL never writes outside the test's own database.
  - No `Thread.sleep` to order stages: each stage ends when its calls return.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included, with the moved ITs keeping their test counts.
  - `TournamentDayLoadIT` repeated 5 times without a failure, and under 60 seconds each.
  - Each `QueryPlanIT` assertion fails when its index is dropped (checked once by hand, then restored).
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - `Concurrently.repeat(times, call)` added beside `run`, for ITs that fire one call N times.
  - Thin domain wrappers stay in `MatchmakerIT`, `EnterTournamentIT`, `GroupLeaderboardIT` and `UnclaimedRewardIT` (`joinInParallel`, `enterInParallel`, `readWhile`, `claimAndEnterTogether`); each delegates to `Concurrently.run`.
  - Scores are checked exactly, not as an upper bound: every group starts in stage 1, so a started member's score equals their stage-2 level-ups. That also proves stage 3 changed no score.
  - Rewards are checked through each user's coin equation, against ranks read from MySQL in tie order (score, `last_scored_at`, id).
  - `TournamentDayLoadIT` also asserts that stage 1 left both started and unfilled groups, so no invariant passes on empty sets. It runs in about 25 s.
  - `QueryPlanIT` data has 19,800 participations, not 20,000: 200 day-two groups stay open with 4 members, so the open-group query has rows to find.
  - `QueryPlanIT` also covers the rank lookup (`findByTournamentIdAndUserId`) and the primary-key writes (`levelUp`, `findByIdForUpdate`, `chargeFee`, `addMember`, `markStarted`): every hot-path statement.
  - Scoring and the country point find the participation through `uk_participations_tournament_user`; the test pins that key.
  - Last entry asserts the key, not "1 row": `EXPLAIN`'s row count is an estimate.
  - The `INSERT` target row of the country point reports `ALL`; it is the write, not a read, so it is exempt.
  - Index removal was checked with invisible indexes (`ALTER INDEX … INVISIBLE`), not `DROP`: foreign keys need them. 9 of 13 tests failed; the 4 primary-key-only tests can't be hidden.
  - The seed fixes the requests and the order they are sent in, not how the server interleaves them. Groups form in parallel, so who is held back varies between runs; a failure replays the same load, not the same run.
  - Stage 5 also has a fixed 5% of started members who never claim (review): their entry must get `UNCLAIMED_REWARD`, with no day-two row and no fee. Otherwise a missing T8 check would pass unseen.

## History
