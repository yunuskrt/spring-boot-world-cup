# Phase 13a — Claim Reward

## Status

Complete

## Goals

Open Questions 1 and 2 below were settled on 2026-12-13: 1 as recommended, 2 against the recommendation (every place in a started group claims, 3rd to 5th with no coins). The Goals follow them.

- **`mysql-db-dump.sql`:** `participations.reward_claimed_at DATETIME(6) NULL`.
- **`tournament/group/Participation.java`:** map `rewardClaimedAt`, so Hibernate validates it.
- **`common/ErrorCode.java`:** add `TOURNAMENT_NOT_ENDED` (409), `NO_REWARD_TO_CLAIM` (409) and `REWARD_ALREADY_CLAIMED` (409), with the messages in Contract.
- **`tournament/group/LastEntry.java`:** a record with the user's newest participation as a claim needs it: participation id, group id, the tournament's `endsAt`, the group's `startedAt`, `rewardClaimedAt`.
- **`tournament/group/ParticipationRepository.java`:**
  - `Optional<LastEntry> findLastEntry(long userId)`: one JPQL constructor query joining the tournament and the group, newest participation first, `LIMIT 1`, through `idx_participations_user`.
  - `int claimReward(long participationId, long reward, Instant now)`: the native statement in Concurrency. `@Modifying(clearAutomatically = true, flushAutomatically = true)`, like the coin updates in `UserRepository`.
- **`tournament/reward/GroupReward.java`** (pure): `static long forRank(int rank)`: 10,000 for 1, 5,000 for 2, 0 for 3 to 5. A rank outside 1–5 throws `IllegalArgumentException` (G4).
- **`tournament/reward/RewardRejectedException.java`:** a `BusinessException` taking an `ErrorCode`, like `EntryRejectedException`.
- **`tournament/reward/RewardClaimService.java`:** `@Transactional(isolation = READ_COMMITTED, timeout = TransactionTimeouts.WRITE_SECONDS) UserProgressResponse claim(long userId)`, running the steps in Claim.
- **`tournament/reward/RewardClaimController.java`:** `POST /api/v1/users/{userId}/reward-claims`, `userId` `@Positive`, no body, `200` with `UserProgressResponse`.
- **`context/api-contract.md`:**
  - endpoint 4: the claim pays a pending refund from an unfilled group and answers `200`; 3rd to 5th place claim with no coins (`200`), which settles the tournament; check 4 becomes "`NO_REWARD_TO_CLAIM` (the group never started)"; `TOURNAMENT_NOT_ENDED` means "results not final yet (20:01 UTC)"; parallel claims pay once, for every place;
  - the error table's `NO_REWARD_TO_CLAIM` row: "group never started (its refund already paid), or never entered".
- **`context/project-overview.md`:**
  - Open Question 11: claims decided (user row lock, then a conditional `UPDATE … WHERE reward_claimed_at IS NULL`); its Status becomes **Decided**.
  - Feature B's Claim reward bullet: every place in a started group claims (3rd to 5th get no coins), the claim pays a pending refund, and claims open at 20:01 UTC.
- **`context/docs/manual-api-testing.md`:** rewrite the Phase 13 section for after 23:01 Turkey time, on the stack left by Phases 07 to 12:
  - 10 parallel claims by `$O2` (1st): one `200` with +10,000, nine `REWARD_ALREADY_CLAIMED`;
  - `$A` (2nd): +5,000; `$O1` (3rd): `200`, coins unchanged; a second claim: `REWARD_ALREADY_CLAIMED`;
  - `$S1` (refund already paid in Phase 12) and `$N` (never entered): `NO_REWARD_TO_CLAIM`.
- **Tests:**
  - `tournament/reward/GroupRewardTest.java` (pure): ranks 1 to 5, and 0 and 6 rejected.
  - `tournament/reward/RewardClaimServiceTest.java` (Mockito, fixed `Clock`): the check order; a refund ends the claim with `200` and claims nothing; nothing is written for a rejected claim.
  - `tournament/reward/RewardClaimControllerTest.java` (`@WebMvcTest`): mapping, `200` body, `@Positive` on `userId`, each 409 code in the error shape.
  - `tournament/reward/RewardClaimIT.java` (Testcontainers, fixed `Clock`, past tournaments inserted with `ends_at` in the past):
    - 1st place gets +10,000 and 2nd +5,000; 3rd to 5th get `200` with coins unchanged; `reward_claimed_at` is set for all of them;
    - a tie is broken by who reached the score first;
    - results not final yet (`ends_at` 30 seconds ago): `TOURNAMENT_NOT_ENDED`; exactly at `ends_at` + grace the claim pays;
    - an unfilled group with a pending refund: `200`, +1,000; the next claim gets `NO_REWARD_TO_CLAIM`;
    - never entered: `NO_REWARD_TO_CLAIM`; unknown user: `USER_NOT_FOUND`;
    - a second claim gets `REWARD_ALREADY_CLAIMED` and changes nothing, for 1st and for 4th place;
    - **concurrency:** 20 parallel claims by the 1st-place user: exactly one `200`, the rest `REWARD_ALREADY_CLAIMED`, coins +10,000 once;
    - **concurrency:** a claim in parallel with 20 level-ups by that user: the reward once, every level-up counted.

## Contract

`POST /api/v1/users/{userId}/reward-claims`, no body, `200` `UserProgressResponse`.

| Place in the last tournament | Claim answers |
| --- | --- |
| 1st | `200`, coins +10,000 |
| 2nd | `200`, coins +5,000 |
| 3rd to 5th | `200`, coins unchanged |
| Group never started, refund pending | `200`, coins +1,000 (the refund) |
| Group never started, refund paid | `NO_REWARD_TO_CLAIM` |
| Never entered | `NO_REWARD_TO_CLAIM` |
| Results not final yet | `TOURNAMENT_NOT_ENDED` |
| Already claimed | `REWARD_ALREADY_CLAIMED` |

| Code | HTTP | Message |
| --- | --- | --- |
| `TOURNAMENT_NOT_ENDED` | 409 | `This tournament's results are not final yet.` |
| `NO_REWARD_TO_CLAIM` | 409 | `Your last tournament has no reward to claim.` |
| `REWARD_ALREADY_CLAIMED` | 409 | `You have already claimed this reward.` |

## Claim

1. Lock the user row (`findByIdForUpdate`), else `USER_NOT_FOUND`.
2. `feeRefunder.refundPending(userId)`. If it refunded, read the user back and return `200`: the claim settled an unfilled group (Open Question 1).
3. `findLastEntry(userId)`; none → `NO_REWARD_TO_CLAIM` (never entered).
4. `TournamentSchedule.areResultsFinal(now, endsAt, grace)` is false → `TOURNAMENT_NOT_ENDED`.
5. `startedAt` is empty → `NO_REWARD_TO_CLAIM` (the group never started; its refund was already paid).
6. `rewardClaimedAt` is set → `REWARD_ALREADY_CLAIMED`.
7. `reward = GroupReward.forRank(GroupRanking.rankOf(userId, findGroupEntries(groupId)))`: Phase 11's rank, with Phase 09's tie rule.
8. `claimReward(participationId, reward, now)`; 0 rows → `REWARD_ALREADY_CLAIMED` (the safety net; the user lock makes it unreachable). A reward of 0 still sets `reward_claimed_at`.
9. Read the user back and return `200`.

`now` is read once from the injected `Clock`. "Last tournament" is the user's newest participation: the one T8 refers to.

## Concurrency

```sql
UPDATE participations p
JOIN users u ON u.id = p.user_id
SET u.coins = u.coins + :reward, p.reward_claimed_at = :now
WHERE p.id = :participationId
  AND p.reward_claimed_at IS NULL
```

- **The user row first.** A claim locks the user row before anything else, like a level-up and an entry. Without it, a claim (participation, then user) and a level-up (user, then the same participation, for its refund) could deadlock.
- **Exactly once.** Parallel claims by one user wait for each other on the user row, so the second one reads `reward_claimed_at` already set. The conditional `UPDATE` is the safety net.
- **Atomic add.** `coins + :reward` in SQL, under the user row's lock. Nothing is read in Java and written back.
- **Final ranks only.** A claim runs only once results are final (Phase 12a), so the five rows it ranks no longer change, and reading them without a lock is safe.
- **Row count.** Check `> 0`, not an exact number: MySQL may count the user row too, and with a reward of 0 the user row doesn't change.

## Open Questions

Settled on 2026-12-13.

1. **What a claim does for a group that never filled.** Phase 12b decided the refund is paid "on the user's next request (level-up, entry or claim)". The contract still answered `NO_REWARD_TO_CLAIM` for "the group never started", and a 409 rolls the transaction back, refund included.
   - **Options:**
     - (a) The claim pays the pending refund and answers `200` with the updated progress. Once the refund is paid (by this claim or an earlier level-up or entry), a claim answers `NO_REWARD_TO_CLAIM`.
     - (b) The claim never refunds and always answers `NO_REWARD_TO_CLAIM` for an unfilled group.
   - **Recommended:** (a). It keeps the 12b decision, and a player who taps "claim" after 20:01 gets their fee back.
   - **Decided: (a).**
   - **Status:** Decided

2. **Which places claim** (project Open Question 4, decided in Phase 13b). It shapes what a claim answers for 3rd to 5th place.
   - **Options:**
     - (a) Only 1st and 2nd place claim; 3rd to 5th get `NO_REWARD_TO_CLAIM` and never block entry.
     - (b) Every place in a started group claims, even with nothing to win: 3rd to 5th get `200` with no coins, and until then they can't enter again.
   - **Recommended:** (a).
   - **Decided: (b), against the recommendation.** 3rd to 5th claim with no coins. Groups that never filled are settled by their refund (project Open Question 3) and need no claim.
   - **Status:** Decided

## Out of Scope

- Blocking entry until the last result is claimed (T8, `UNCLAIMED_REWARD`): Phase 13b.
- Claiming any tournament but the last one: T8 means there is at most one unclaimed result.
- Rewards for 3rd to 5th place, or rewards that expire: not in the brief.

## Notes

- Scope: the claim endpoint and its rules. Entry is unchanged until 13b.
- Depends on: Phase 12a (`areResultsFinal`, `TournamentProperties.resultsGrace`), Phase 12b (`FeeRefunder`), Phase 11 (`GroupRanking`), Phase 09 (`findGroupEntries`, the tie order).
- Constraints:
  - The server computes rank and reward; the request carries no body.
  - `GroupReward` is pure: no Spring, JPA or I/O.
  - The user row is the first row a writer locks.
  - Never read-modify-write a balance in Java.
  - Every time check reads the injected `Clock`.
  - Every table change is in `mysql-db-dump.sql`.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included.
  - The two parallel tests repeated 15 times without a failure.
  - After 23:01 Turkey time, on the stack left by Phases 07 to 12: the Phase 13 section of `context/docs/manual-api-testing.md`.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - `ParticipationRepository.refund` is now `@Modifying(clearAutomatically = true, flushAutomatically = true)`: a claim that pays a refund reads the user back, and without it read a stale cached `User` (12b review finding 4).
  - `FeeRefunder.refundPending(userId, now)` takes `now` from its caller and no longer reads the `Clock`: a claim reads the time once, as Claim says, so the refund and the claim's checks agree at 20:01 (review finding 1). `UserService` and `EntryRegistrar` now inject the `Clock` to pass it.

## History
