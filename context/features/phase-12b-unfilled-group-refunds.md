# Phase 12b — Unfilled Group Refunds

## Status

Complete

## Goals

Open Questions 1 and 2 below were settled on 2026-12-13: 1 as recommended, 2 against the recommendation (on the user's next request, not by a scheduled job). The Goals follow them.

- **`mysql-db-dump.sql`:** `participations.refunded_at DATETIME(6) NULL`.
- **`tournament/group/Participation.java`:** map `refundedAt`, so Hibernate validates it.
- **`tournament/group/ParticipationRepository.java`:**
  - `Optional<Long> findLatestParticipationId(long userId)`: the user's newest participation, `ORDER BY id DESC LIMIT 1` through `idx_participations_user`.
  - `int refund(long participationId, long fee, Instant now, Instant finalBefore)`: the native statement in Refund.
- **`tournament/group/FeeRefunder.java`:** `@Transactional(propagation = MANDATORY) long refundPending(long userId)`. It finds the user's newest participation, tries the refund, and returns the coins refunded: 1,000 or 0. `finalBefore` is `now - grace` (Phase 12a).
- **`user/UserService.java`:** `levelUp` calls `refundPending` right after its `UPDATE users`, before the read-back, so the response shows the refunded coins.
- **`tournament/entry/EntryRegistrar.java`:** `register` calls `refundPending` right after the user row lock. The coins check (T2) counts the refund, so a user with 500 coins and a pending refund can enter.
- **`context/project-overview.md`:**
  - Open Question 3 becomes **Decided**.
  - Open Question 11 gains the refund next to Claims.
  - Features A and B note that a level-up or entry first returns a pending refund.
- **`context/api-contract.md`:**
  - endpoints 2 and 3: a pending refund is paid first, and the response includes it;
  - drop the remaining ⚠️ OQ 3 markers (`NO_REWARD_TO_CLAIM`, endpoint 4's check 4).
- **`context/docs/manual-api-testing.md`:** rewrite the Phase 12 section. Run Phases 07 to 11 before 23:00 Turkey time and this section after 23:01, on the same stack. A level-up by `$S1` and `$S2` returns 1,000 + 25 more coins, the next one only 25, and the started group's scores and ranks don't change.
- **Tests:** `tournament/group/FeeRefundIT.java` (Testcontainers, fixed `Clock`; past tournaments inserted with `ends_at` in the past):
  - a level-up refunds an unstarted group's fee once: coins `+1,000 +25`, `refunded_at` set, and the response shows it. The next level-up adds only 25;
  - an entry into today's tournament refunds yesterday's unstarted group in the same request, and a user with 500 coins can enter thanks to it;
  - no refund for a started group, for a tournament whose results aren't final yet (`ends_at` 30 seconds ago), or for a user who never entered;
  - a level-up rolled back after the refund rolls the refund back too;
  - **concurrency:** parallel level-ups by a user with a pending refund → exactly one refund: coins end at `start + 1,000 + 25 × level-ups`;
  - **concurrency:** a parallel entry and level-ups by that user → one refund, one fee, every level-up counted.

## Refund

```sql
UPDATE participations p
JOIN tournaments t ON t.id = p.tournament_id
JOIN tournament_groups g ON g.id = p.group_id
JOIN users u ON u.id = p.user_id
SET u.coins = u.coins + :fee, p.refunded_at = :now
WHERE p.id = :participationId
  AND p.refunded_at IS NULL
  AND g.started_at IS NULL
  AND t.ends_at <= :finalBefore
```

- **Only the newest participation can be pending.** A user can enter a later tournament only after this one's results are final, and that entry is a request, so it pays the refund. So a pending refund is always the user's newest participation, and one indexed row is enough to find it.
- **Final groups only.** `t.ends_at <= now - grace` (Phase 12a) means the group can no longer start or gain a member, so nothing else writes this participation.
- **Exactly once.** `refunded_at IS NULL` is checked by the statement that adds the coins. A user's requests also wait for each other on the user row, which both callers lock first.
- **Atomic add.** `coins + :fee` runs under the user row's lock. Nothing is read in Java and written back.
- **Same transaction** as the level-up or entry. A rejected entry rolls the refund back with it, so "a failed entry changes nothing" still holds.
- **Lock order.** The user row first, then the old participation, then (in a level-up) today's participation and the country counter. Every writer keeps this order, so no deadlock cycle can form.

## Performance

- **Level-ups** gain one probe of `idx_participations_user` and, for a user who has entered before, three primary-key reads. No row is written unless a refund is due.
- **Users who never come back** keep their refund pending: the coins are returned the next time they level up or enter (Open Question 2).
- **No job, no scheduler,** and nothing runs when nobody plays.

## Open Questions

Settled on 2026-12-13.

1. **What a group that never filled gets** (project Open Question 3).
   - **Options:**
     - (a) Every member gets the 1,000-coin fee back. Nobody ranks and nobody gets a reward. The participation is settled, so it never blocks the next entry (T8).
     - (b) No refund: the fee is lost.
   - **Recommended:** (a). The members paid to compete and never could (T4). (b) punishes players for how the matchmaking happened to fall.
   - **Decided: (a).** The 1,000-coin fee is refunded to every member.
   - **Status:** Decided

2. **When the refund happens.**
   - **Options:**
     - (a) A scheduled job: about a minute after the results are final, and again after any downtime.
     - (b) On the user's next request (level-up, entry or claim).
     - (c) Both.
   - **Recommended:** (a). The coins come back even if the user never returns, and every response shows the right balance. (b) adds a check to the hot level-up path, and leaves the balance wrong until the user's next request. (c) adds that check for little benefit, since the job catches up after downtime.
   - **Decided: (b), against the recommendation.** On the user's next level-up or entry; Phase 13 adds the claim. No scheduled job.
   - **Status:** Decided

## Out of Scope

- The claim endpoint and its refund call, rewards for 1st and 2nd place, and blocking entry until they are claimed: Phase 13. It treats a refunded participation as settled.
- Refunds on reads: `GET` endpoints never write.
- A scheduled job: decided against (Open Question 2).
- Storing final ranks: Phase 11 computes them, and Phase 12a makes them final.

## Notes

- Scope: refunds for groups that never filled, paid on the user's next level-up or entry.
- Depends on: Phase 12a (`areResultsFinal`, the grace period, groups can't start after the end, the write timeout).
- Constraints:
  - Every table change is in `mysql-db-dump.sql`; Hibernate validates the mapping.
  - Never read-modify-write a balance in Java.
  - The refund reads time only from the injected `Clock`.
  - The user row is always the first row a writer locks.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, every earlier phase's tests included.
  - The two parallel tests repeated 15 times without a failure.
  - On a fresh stack: the Phase 07 to 11 sections of `context/docs/manual-api-testing.md` before 23:00 Turkey time, and the Phase 12 section after 23:01.
  - `EXPLAIN` on the newest-participation lookup with a few thousand participations: it uses `idx_participations_user` and reads one row.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - The level-up rollback test wraps `UserService.levelUp` in an outer transaction marked rollback-only. In a real level-up nothing can fail after a refund: a user with a pending refund hasn't entered today, so scoring touches no row.
  - Added `FeeRefundIT` case: an entry rejected with `LEVEL_TOO_LOW` rolls its refund back.
  - `manual-api-testing.md`'s "Phases at a glance" row for Phase 12 now says it is tested by hand after 20:01 UTC.
  - Added (review): `TournamentProperties` rejects a grace over 4 h. A longer one would let an entry at 00:00 skip yesterday's refund, which then is never found.

## History
