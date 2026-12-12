# Phase 05 — Update Level

## Status

Complete

## Goals

- **`common/ErrorCode.java`:** add `USER_NOT_FOUND` (404).
- **`user/UserNotFoundException.java`:** a `BusinessException` with `USER_NOT_FOUND` and a fixed message, e.g. "No user exists with this id." The message never echoes the id.
- **`user/User.java`:** add the constant `LEVEL_UP_COINS = 25` (U5), next to `STARTING_LEVEL` and `STARTING_COINS` (Open Question 3).
- **`user/UserRepository.java`:** add one atomic update (Open Question 1):

  ```java
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE User u SET u.level = u.level + 1, u.coins = u.coins + :coins WHERE u.id = :id")
  int levelUp(@Param("id") long id, @Param("coins") long coins);
  ```

  It returns the number of rows changed: 1, or 0 when no user has that id.
- **`user/UserService.java`:** `UserProgressResponse levelUp(long userId)`, `@Transactional`:
  1. runs `userRepository.levelUp(userId, User.LEVEL_UP_COINS)`;
  2. throws `UserNotFoundException` when it changed 0 rows;
  3. reads the user back in the same transaction and returns `UserProgressResponse.from(user)`.
- **`user/UserController.java`:** `POST /api/v1/users/{userId}/level-ups`, with `@PathVariable @Positive long userId` and no request body. It returns **200** with `UserProgressResponse`.
- **`context/api-contract.md`:** endpoint 2 drops the ⚠️ OQ 18 marker and states that every call counts (Open Question 2). The ⚠️ OQ 7, 8 marker on scoring stays: scoring is Phase 08.
- **`context/project-overview.md`:** Open Question 18 becomes **Decided**. Open Question 11 records the mechanism chosen for level-ups (its other bullets stay open for Phases 07 and 13).
- **Tests:**
  - `user/UserServiceTest.java` (Mockito): `levelUp` passes 25 coins to the repository and returns the progress read back; 0 rows changed throws `UserNotFoundException` and reads nothing.
  - `user/UserControllerTest.java` (`@WebMvcTest`): **200** and the body on success. **400** `VALIDATION_FAILED` with `fieldErrors[0].field = "userId"` for `0`, `-1` and `abc`. **404** `USER_NOT_FOUND` when the service throws it. **405** for `GET` on the path.
  - `user/LevelUpIT.java` (Testcontainers, real HTTP):
    - one level-up on a new user returns **200** with level 2 and 5,025 coins, and the row in MySQL matches;
    - an unknown id returns **404** `USER_NOT_FOUND`, and no row changes;
    - **concurrency:** 50 parallel level-ups for one user leave it at level 51 with 5,000 + 50 × 25 = 6,250 coins, and the 50 responses show levels 2 to 51, each exactly once.

## Contract

`POST /api/v1/users/{userId}/level-ups`, from `api-contract.md` endpoint 2. No request body.

```http
HTTP/1.1 200 OK
Content-Type: application/json

{"id":1,"username":"player_1","level":2,"coins":5025,"country":"FRANCE"}
```

| Case | Response |
| --- | --- |
| Existing user | **200** `UserProgressResponse`, level +1, coins +25 |
| `{userId}` is `0`, negative or not a number | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "userId"` |
| No user has that id | **404** `USER_NOT_FOUND` |

- The response shows the user right after *this* level-up. The `UPDATE` locks the row until the transaction commits, so a parallel level-up waits and can't change the values read back.
- A body sent anyway is ignored. Nothing in a request can set a level or coins.

## Concurrency

The shared state is one user's `level` and `coins`. N parallel calls must give exactly +N levels and +25·N coins.

- **Mechanism:** one atomic `UPDATE users SET level = level + 1, coins = coins + 25 WHERE id = ?`. MySQL computes the new values from the row as it is when the update runs, under a row lock, so no update is lost and nothing is read and written back from Java.
- The read-back runs in the same transaction, after the update, while the row lock is still held.
- No `@Version` and no `SELECT … FOR UPDATE` (Open Question 1).
- **Proof:** the 50-request test in `LevelUpIT`.

## Open Questions

All three were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`, each as recommended.

1. **How concurrent level-ups stay correct** (project Open Question 11, for level-ups).
   - **Options:**
     - (a) One atomic SQL update: `SET level = level + 1, coins = coins + 25`, then read the row back.
     - (b) Optimistic locking: a `@Version` column; load, change in Java, save, and retry on conflict.
     - (c) Pessimistic locking: `SELECT … FOR UPDATE`, change in Java, save.
   - **Recommended:** (a). One statement and one row lock, no retries, no extra column. (b) fails often on exactly the hot path (one player tapping fast) and needs a retry loop; (c) holds the lock across a read, a Java step and a write. Phase 08 adds the tournament score to the same transaction.
   - **Decided: (a).** One atomic `UPDATE`, then the read-back in the same transaction.
   - **Status:** Decided

2. **Duplicate requests** (project Open Question 18). A client that retries after a timeout counts twice.
   - **Options:**
     - (a) Every call is one level completed. No idempotency key; the README states it as an assumption.
     - (b) An `Idempotency-Key` header, with the keys stored so a repeat returns the first result.
   - **Recommended:** (a). The brief describes one request per completed level and asks for nothing more. (b) needs a new table and its cleanup. It stays in `todo.md` § Deferred.
   - **Decided: (a).** Every call counts. The idempotency key stays deferred.
   - **Status:** Decided

3. **Where the 25-coin reward is defined.**
   - **Options:**
     - (a) A constant, `User.LEVEL_UP_COINS = 25`, next to the starting values.
     - (b) A configuration property, e.g. `game.level-up-coins`, bound with `@ConfigurationProperties`.
   - **Recommended:** (a). The brief fixes the number, like the starting coins and level. A property suggests it's meant to change, and adds a class and validation for no gain.
   - **Decided: (a).** `User.LEVEL_UP_COINS = 25`.
   - **Status:** Decided

## Out of Scope

- Adding to the tournament score (T5): Phase 08, in this same transaction.
- A level or coins ceiling. `level` is an `INT`, which no player reaches the end of.
- Reading a user without leveling up (`GET /users/{id}`): not in the brief's requests.

## Notes

- Scope: UpdateLevelRequest end to end, with the lost-update race proven closed.
- Depends on: Phase 04 (`UserController`, `UserService`, `UserProgressResponse`, `User`), Phase 03 (the error shape, `BusinessException`, path-variable validation).
- Constraints:
  - The server is authoritative: the request carries nothing but the id in the path.
  - Never read-modify-write the level or coins in Java (`coding-standards.md` § Data).
  - `@Transactional` on `levelUp`. The update and the read-back share one transaction.
  - The controller stays thin; the service returns a DTO.
  - Look up `@Modifying` and its `clearAutomatically` / `flushAutomatically` options for Spring Data JPA 4 with Context7.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up (`docker compose up --build -d`), the Phase 05 checks in `context/docs/manual-api-testing.md`:
    - a level-up on a new user → **200**, level 2, 5,025 coins;
    - `999999` → **404** `USER_NOT_FOUND`; `0`, `-1`, `abc` → **400** with `fieldErrors[0].field = "userId"`;
    - 50 parallel level-ups, then one more → level 52, 6,275 coins;
    - stop the stack afterwards.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.

## History

- Phase 05 — Update Level: atomic +1 level/+25 coins, parallel-safe
