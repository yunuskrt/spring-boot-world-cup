# Phase 07b — Enter Tournament

## Status

Complete

## Goals

The Goals assume Open Questions 1 to 3 below are decided as recommended. If one is decided otherwise, the Goals change with it before `/feature load`.

- **`common/ErrorCode.java`:** add the four entry rejections. Each message is fixed and never echoes ids.
  - `TOURNAMENT_NOT_ACTIVE` (409): "No tournament is running. Entry is open from 00:00 to 20:00 UTC."
  - `ALREADY_ENTERED` (409): "You have already entered today's tournament."
  - `LEVEL_TOO_LOW` (422): "Entering a tournament requires level 20."
  - `INSUFFICIENT_COINS` (422): "Entering a tournament costs 1000 coins."
- **`tournament/entry/EntryEligibility.java`:** a pure rule class: no Spring, JPA or I/O.
  - Constants `MINIMUM_LEVEL = 20` and `ENTRY_FEE = 1_000` (T2).
  - `static Result check(int level, long coins)`, where `enum Result { ELIGIBLE, LEVEL_TOO_LOW, INSUFFICIENT_COINS }`. Level is checked first.
- **`tournament/entry/EntryRejectedException.java`:** a `BusinessException` with a public constructor `(ErrorCode code)` and the code's default message. One class serves the four rejections, which keeps the package small; clients branch on `code`.
- **`user/UserRepository.java`:**
  - `Optional<User> findByIdForUpdate(long id)`: `@Lock(PESSIMISTIC_WRITE)` on `SELECT u FROM User u WHERE u.id = :id`.
  - `int chargeFee(long id, long fee)`: `@Modifying` `UPDATE User u SET u.coins = u.coins - :fee WHERE u.id = :id AND u.coins >= :fee`. It must change 1 row.
- **`tournament/group/ParticipationRepository.java`:**
  - `boolean existsByTournamentIdAndUserId(long tournamentId, long userId)`.
  - `List<GroupLeaderboardEntry> findGroupEntries(long groupId)`: a JPQL constructor expression joining `Participation` to `User` on `userId`, ordered by `score DESC, id` (Open Question 3).
- **`tournament/group/TournamentGroupRepository.java`:** reads the group back for its `startedAt`, with the inherited `findById`.
- **`leaderboard/GroupLeaderboardResponse.java`**, `record (long tournamentId, long groupId, Instant startedAt, List<GroupLeaderboardEntry> entries)`, and **`leaderboard/GroupLeaderboardEntry.java`**, `record (long userId, String username, Country country, int score)`. They are the contract's shapes; the `leaderboard/` package starts here (`coding-standards.md` § Project Rules).
- **`tournament/entry/EntryRegistrar.java`:** `GroupLeaderboardResponse register(long userId, TournamentInfo tournament)`, annotated `@Transactional(isolation = Isolation.READ_COMMITTED)`. Steps, in this order (see [Concurrency](#concurrency)):
  1. `findByIdForUpdate(userId)`. A missing user is `UserNotFoundException`; it can't happen, because users are never deleted.
  2. `existsByTournamentIdAndUserId` → `ALREADY_ENTERED`.
  3. `EntryEligibility.check(level, coins)` → `LEVEL_TOO_LOW` or `INSUFFICIENT_COINS`.
  4. `matchmaker.join(tournament.id(), userId, user.getCountry())` → the group id.
  5. `chargeFee(userId, ENTRY_FEE)`. A result other than 1 is an `IllegalStateException`.
  6. Build the response from the group (`startedAt`) and `findGroupEntries(groupId)`.
- **`tournament/entry/TournamentEntryService.java`:** `GroupLeaderboardResponse enter(long userId)`, with no transaction:
  1. `userRepository.existsById(userId)` → `USER_NOT_FOUND`.
  2. `tournamentService.currentTournament()`; empty → `TOURNAMENT_NOT_ACTIVE`. This runs outside any transaction, as Phase 06 requires.
  3. `entryRegistrar.register(userId, tournament)`.
- **`tournament/entry/TournamentEntryController.java`:** `POST /api/v1/users/{userId}/tournament-entries`, with `@PathVariable @Positive long userId` and no body. It returns **201** with `GroupLeaderboardResponse`.
- **`context/api-contract.md`:**
  - drop the ⚠️ OQ 5 marker from `TOURNAMENT_NOT_ACTIVE` and the ⚠️ OQ 12 marker from `ALREADY_ENTERED`;
  - in endpoint 3, note that check 4, `UNCLAIMED_REWARD`, arrives with Phase 13.
- **`context/project-overview.md`:**
  - Open Questions 5 and 12 become **Decided**.
  - Open Question 11 gains "Entry fee (Phase 07b): user row lock, then `coins = coins - 1000 WHERE coins >= 1000`".
- **`context/docs/manual-api-testing.md`:** make the Phase 07 section match what was built, e.g. no `UNCLAIMED_REWARD` until Phase 13.
- **Tests:**
  - `tournament/entry/EntryEligibilityTest.java`, with no mocks: level 19, 20 and 21 × coins 999, 1,000 and 1,001; a user failing both gets `LEVEL_TOO_LOW`.
  - `tournament/entry/TournamentEntryServiceTest.java` (Mockito):
    - an unknown user → `USER_NOT_FOUND`, and the tournament isn't looked up;
    - no current tournament → `TOURNAMENT_NOT_ACTIVE`, and the registrar isn't called;
    - otherwise the registrar gets the tournament.
  - `tournament/entry/EntryRegistrarTest.java` (Mockito):
    - already entered → `ALREADY_ENTERED`, even when the level is too low;
    - level 19 → `LEVEL_TOO_LOW`;
    - 999 coins → `INSUFFICIENT_COINS`;
    - a rejection never calls `join` or `chargeFee`.
  - `tournament/entry/TournamentEntryControllerTest.java` (`@WebMvcTest`):
    - **201** and the body;
    - **400** with `fieldErrors[0].field = "userId"` for `0`, `-1` and `abc`;
    - **404** `USER_NOT_FOUND`, **409** `TOURNAMENT_NOT_ACTIVE` and `ALREADY_ENTERED`, **422** `LEVEL_TOO_LOW` and `INSUFFICIENT_COINS`;
    - **405** for `GET`.
  - `tournament/entry/EnterTournamentIT.java` (Testcontainers, fixed `Clock` inside the window, real HTTP):
    - a level-20 user → **201**: `tournamentId`, `groupId`, `startedAt: null`, entries `[self, score 0]`. MySQL shows 4,000 coins and one participation;
    - the same user again → **409** `ALREADY_ENTERED`, coins unchanged;
    - level 19 → **422** `LEVEL_TOO_LOW`; level 20 with 999 coins → **422** `INSUFFICIENT_COINS`. In both cases: no coins taken, no participation;
    - five users from five countries → one `groupId`. The fifth response has `startedAt` equal to the clock and 5 entries;
    - **concurrency:** 10 parallel entries by one user → one **201** and nine **409** `ALREADY_ENTERED`. The fee is taken once (4,000 coins) and there is one participation;
    - **concurrency:** 50 users, 10 per country, entering in parallel → 50 × **201**, 10 started groups of one user per country, and each user charged exactly once.

## Contract

`POST /api/v1/users/{userId}/tournament-entries`, from `api-contract.md` endpoint 3. No request body.

```http
HTTP/1.1 201 Created
Content-Type: application/json

{"tournamentId":1,"groupId":3,"startedAt":null,
 "entries":[{"userId":42,"username":"player_42","country":"FRANCE","score":0}]}
```

| Case | Response |
| --- | --- |
| Eligible user, window open | **201** `GroupLeaderboardResponse`, coins −1,000 |
| `{userId}` is `0`, negative or not a number | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "userId"` |
| No user has that id | **404** `USER_NOT_FOUND` |
| 20:00–24:00 UTC | **409** `TOURNAMENT_NOT_ACTIVE` |
| Already in today's tournament | **409** `ALREADY_ENTERED` (Open Question 2) |
| Below level 20 | **422** `LEVEL_TOO_LOW` |
| Fewer than 1,000 coins | **422** `INSUFFICIENT_COINS` |

- The checks run in the contract's order and stop at the first failure. A failed entry takes no coins and joins no group.
- `UNCLAIMED_REWARD` (contract check 4) is added in Phase 13, between `ALREADY_ENTERED` and `LEVEL_TOO_LOW`.
- The window is checked once, before the transaction. An entry that passes the check at 19:59:59.9 counts, even if it commits just after 20:00.
- The response is the group right after this entry: the members committed so far, and this user.

## Concurrency

The invariants: one entry per user per tournament, and the fee taken exactly once, never below 0 coins. Phase 07a's group invariants still hold.

- **The user row is locked first** (`SELECT … FOR UPDATE`, Open Question 1). A user's parallel entries then run one after another. The second one sees the first's participation and gets `ALREADY_ENTERED` before any coins move.
- **The checks read the locked row**, so they follow the contract's order with one consistent view: level and coins can't change underneath them.
- **The fee** is `coins = coins - 1000 WHERE coins >= 1000`, under the lock. The condition guards the `CHECK (coins >= 0)` even if a future change drops the lock.
- **Lock order:** user row → country row → `NEW_GROUP` row (only when opening a group, Phase 07a) → group row → participation insert. Level-ups (Phase 05) lock only the user row, so they can't form a cycle with an entry.
- **Read committed**, as in Phase 07a: the already-entered read comes after the user lock and sees every committed entry.
- **Safety nets:** `uk_participations_tournament_user` rejects a second entry even if the lock were bypassed. `chk_users_coins` rejects a negative balance.
- **Proof:** the two concurrency tests in `EnterTournamentIT`.

## Open Questions

To settle before `/feature load`, in English and Turkish via `AskUserQuestion`.

1. **How one user's parallel entries take the fee once.**
   - **Options:**
     - (a) Lock the user row first, then run the checks in the contract's order, then charge with `coins = coins - 1000 WHERE coins >= 1000`.
     - (b) No user lock: charge with the conditional update, and let the (tournament, user) unique key reject a second entry. The error code is then worked out after the fact.
   - **Recommended:** (a). The contract fixes the check order (`ALREADY_ENTERED` before `LEVEL_TOO_LOW` before `INSUFFICIENT_COINS`), and only one consistent view of the user can honour it. The lock also stops a second entry before it reaches matchmaking. With (b), a parallel duplicate could take a group slot and then roll back, and a user both already entered and short of coins could get the wrong error.
   - **Decided: (a).** Lock the user row first, check in the contract's order, then charge conditionally.
   - **Status:** Decided

2. **Entering the same tournament twice** (project Open Question 12).
   - **Options:**
     - (a) **409** `ALREADY_ENTERED`, no fee, nothing changes.
     - (b) Idempotent: **200** with the group the user is already in.
   - **Recommended:** (a). It is what the contract says. A client can't mistake a second tap for a new entry, and the group is still readable through endpoint 6.
   - **Decided: (a).** **409** `ALREADY_ENTERED`, no fee, nothing changes.
   - **Status:** Decided

3. **What the response holds before Phase 09** (project Open Question 14, for the entry).
   - **Options:**
     - (a) The contract's `GroupLeaderboardResponse` now: `tournamentId`, `groupId`, `startedAt`, and members ordered by score, then join order. Every score is 0 until Phase 08, and Phase 09 swaps in the tie rule.
     - (b) A smaller entry response now (`tournamentId`, `groupId`), with the leaderboard shape added in Phase 09.
   - **Recommended:** (a). The contract changes once, not twice, and Phase 09 only changes the ordering. The ids let the client call endpoints 5 and 6 later.
   - **Decided: (a).** The full `GroupLeaderboardResponse` now; Phase 09 swaps in the tie rule.
   - **Status:** Decided

## Out of Scope

- `UNCLAIMED_REWARD` and the reward tables: Phase 13.
- Scores rising after the group begins: Phase 08. The real tie rule and `GET /groups/{groupId}/leaderboard`: Phase 09.
- Refunds for groups that never fill: Phase 12.
- Re-checking the window inside the transaction (see Contract).

## Notes

- Scope: EnterTournamentRequest end to end, built on Phase 07a's matchmaking.
- Depends on: Phase 07a (`Matchmaker`, `participations`), Phase 06 (`TournamentService.currentTournament()`, which must be called outside a transaction), Phase 05 (`UserNotFoundException`), Phase 03 (the error shape).
- Constraints:
  - The server is authoritative: the request carries only the user id. Level, coins, country, tournament and group are all server-side.
  - Never read-modify-write coins in Java: the fee is an atomic update under the row lock.
  - The controller stays thin; the services return DTOs, never entities.
  - `EntryEligibility` imports nothing from Spring, JPA or I/O, and is tested at 19/20/21 and 999/1,000/1,001.
  - `StatusController` stays untouched.
  - Look up with Context7:
    - `@Lock(LockModeType.PESSIMISTIC_WRITE)` on a Spring Data JPA query method, and the SQL it gives on MySQL;
    - JPQL constructor expressions with a join on an id field.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up, the Phase 07 checks in `context/docs/manual-api-testing.md`, including the 10-parallel-entries check from its Phase 14 table. Then stop the stack.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.

- **Deviations recorded during implementation**
  - The 422 codes use `HttpStatus.UNPROCESSABLE_CONTENT`, Spring 7's name for 422 (RFC 9110). `UNPROCESSABLE_ENTITY` is deprecated there. The status on the wire is the same.
  - Review: the country lock is held to commit, so the work after `join` is cut back.
    - `chargeFee` runs before `join` (steps 4 and 5 swap). The user row is already locked, and a failed join still rolls the fee back.
    - `register` returns the group id. `TournamentEntryService` builds the response after commit, through the new `leaderboard/GroupLeaderboardService.leaderboardOf(groupId)` (`readOnly`, so `startedAt` and the entries come from one snapshot). Phase 09's group leaderboard endpoint can reuse it.
    - The response is now the group as committed just after this entry, so it may also show members who joined in between.

## History
