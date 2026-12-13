# Phase 13b — Claim Before Re-entry

## Status

Complete

## Goals

Open Question 1 below was settled on 2026-12-13, against the recommendation: every place in a started group must claim before entering again. The Goals follow it.

- **`common/ErrorCode.java`:** add `UNCLAIMED_REWARD` (409, `Claim your last tournament's result before entering a new one.`).
- **`tournament/entry/EntryRegistrar.java`:** after `ALREADY_ENTERED` and before the eligibility checks, reject with `UNCLAIMED_REWARD` when the user's newest participation (`findLastEntry`, 13a) is in a group that started and its `rewardClaimedAt` is empty. Any place, 1st to 5th.
- **`context/api-contract.md`:**
  - endpoint 3: check 4 loses "(added with Phase 13; until then entry goes straight to check 5)";
  - the `UNCLAIMED_REWARD` row: "The user hasn't claimed their last tournament's result: any place in a group that started (T8)";
  - drop the ⚠️ OQ 4 markers (`UNCLAIMED_REWARD`, `NO_REWARD_TO_CLAIM`, endpoint 4).
- **`context/project-overview.md`:**
  - Open Question 4 becomes **Decided**: every place in a started group claims; 3rd to 5th get no coins; unfilled groups are settled by their refund.
  - Feature B's entry checks name the claim check.
- **`context/docs/manual-api-testing.md`:**
  - the Phase 13 row "1st or 2nd place, entering the next day without claiming" becomes "any place in a started group, entering the next day without claiming", and says it needs the next day, so the automated tests cover it;
  - the Phase 07 "Not checked by hand" line for `UNCLAIMED_REWARD` says the same.
- **Tests:**
  - `tournament/entry/EntryRegistrarTest.java`: `UNCLAIMED_REWARD` comes after `ALREADY_ENTERED` and before `LEVEL_TOO_LOW`, and takes no fee.
  - `tournament/entry/UnclaimedRewardIT.java` (Testcontainers, fixed `Clock`; yesterday's tournament inserted with `ends_at` in the past):
    - yesterday's 1st place, unclaimed: entry gets `UNCLAIMED_REWARD`, no fee, no participation; after the claim the entry gets `201`;
    - the same for 4th place, whose claim pays no coins;
    - an unfilled group: the entry pays the refund and gets `201` straight away (Phase 12b still holds);
    - a claimed result: entry gets `201`;
    - **concurrency:** a claim and an entry in parallel by yesterday's 1st place, repeated: the reward is paid exactly once, and an entry that succeeded always came after the claim (never `201` with yesterday's result still unclaimed).

## Re-entry check

- **Where.** In `register`, under the user row lock: after the refund (12b) and `ALREADY_ENTERED`, before `LEVEL_TOO_LOW` and the fee. The order matches `api-contract.md` endpoint 3.
- **What blocks.** The newest participation is in a group with `started_at` set and `reward_claimed_at` empty. No rank is needed: every place claims (Open Question 1).
- **Which participation.** The newest one. `ALREADY_ENTERED` has already ruled out today's, so it is the last tournament T8 refers to, and its results are final: 20:00 + grace (at most 4 h, Phase 12b) is before the next 00:00.
- **Unfilled groups don't block.** Their participation is settled by the refund (project Open Question 3), which this same entry pays first.
- **Why under the lock.** An entry that succeeds makes today's participation the newest, and a claim only looks at the newest. If an entry could slip past an unclaimed result, it could never be claimed. The user row lock serializes the claim and the entry, so one always sees the other's result.
- **Cost.** Entries gain one indexed lookup that `findLastEntry` already joins to the group. No extra query for the rank.

## Open Questions

Settled on 2026-12-13.

1. **Which past results block a new entry** (project Open Question 4). T8 says a user can't enter "until they have claimed their last tournament's rewards", but 3rd to 5th place win nothing.
   - **Options:**
     - (a) Only an unclaimed 1st- or 2nd-place reward blocks. 3rd to 5th place and unfilled groups never block.
     - (b) Every finished participation must be claimed, even with nothing to win: 3rd to 5th place call claim (and get a `200` with no coins) before they can enter again.
   - **Recommended:** (a). There is nothing to claim for 3rd to 5th, and (b) adds one call per player per day.
   - **Decided: (b), against the recommendation.** Every place in a group that started claims; 3rd to 5th get `200` with no coins (Phase 13a). Unfilled groups stay settled by their refund (project Open Question 3), so they never block.
   - **Status:** Decided

## Out of Scope

- The claim endpoint itself: Phase 13a.
- Claiming automatically on entry: the brief makes the player claim (T7, T8).

## Notes

- Scope: T8, entry blocked until the last result is claimed.
- Depends on: Phase 13a (`reward_claimed_at`, `findLastEntry`, the claim endpoint).
- Constraints:
  - The check runs under the user row lock, in the entry's transaction.
  - A rejected entry takes no fee and changes nothing (its refund, if any, rolls back with it).
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included.
  - The parallel claim-and-entry test repeated 15 times without a failure.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - `manual-api-testing.md`: Phase 13a's rewrite had already removed the Phase 13 row "1st or 2nd place, entering the next day without claiming", so the `UNCLAIMED_REWARD` note is a sentence after the Phase 13 table instead.

## History
