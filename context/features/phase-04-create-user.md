# Phase 04 — Create User

## Status

Complete

## Goals

- **`common/ErrorCode.java`:** add `USERNAME_TAKEN` (409).
- **`user/Country.java`:** add `static Country random(RandomGenerator random)`, which picks one of the five countries uniformly (U2) (Open Question 3).
- **`user/User.java`:** add `static User newPlayer(String username, Country country)`, which creates a user at level 1 with 5,000 coins (U1). The two values are named constants, `STARTING_LEVEL` and `STARTING_COINS` (Open Question 3). The existing constructor stays, for tests.
- **`user/CreateUserRequest.java`:** a record `CreateUserRequest(String username)` with `@NotNull`, `@Size(min = 3, max = 20)` and `@Pattern(regexp = "^[A-Za-z0-9_]+$")`. No other field: the client sends nothing the server computes.
- **`user/UserProgressResponse.java`:** a record `UserProgressResponse(long id, String username, int level, long coins, Country country)`, with `static UserProgressResponse from(User user)`.
- **`user/UsernameTakenException.java`:** a `BusinessException` with `USERNAME_TAKEN` and a fixed message, e.g. "This username is already taken."
- **`user/UserService.java`:** `UserProgressResponse createUser(CreateUserRequest request)`, `@Transactional`:
  1. picks the country with `Country.random(randomGenerator)`, through the injected `RandomGenerator`;
  2. saves `User.newPlayer(username, country)` with `saveAndFlush`, so a duplicate fails inside this call;
  3. turns a `DataIntegrityViolationException` from the `uk_users_username` key into `UsernameTakenException`, and rethrows any other integrity violation unchanged (Open Question 1);
  4. returns `UserProgressResponse.from(user)`.
- **`user/UserController.java`:** `POST /api/v1/users`, taking `@Valid @RequestBody CreateUserRequest`. It returns **201** with `UserProgressResponse`, and calls only `UserService`.
- **`context/api-contract.md`:** Open Questions 1 and 16 are decided, so their ⚠️ markers go, along with the "if usernames are generated instead" note under endpoint 1. Endpoint 1 says whether usernames are unique regardless of case (Open Question 2).
- **Tests** (Open Question 4):
  - `user/CountryTest.java` (unit): with a seeded `Random`, 1,000 draws return only the five countries, and each of them appears.
  - `user/UserTest.java` (unit): `newPlayer` gives level 1, 5,000 coins, the given username and country, and no id.
  - `user/UserServiceTest.java` (Mockito): the saved user has the starting values and the country the seeded generator picks. A violation of `uk_users_username` becomes `UsernameTakenException`. Any other violation propagates unchanged.
  - `user/UserControllerTest.java` (`@WebMvcTest`, service mocked): **201** and the body on success. **400** `VALIDATION_FAILED` with `fieldErrors[0].field = "username"` for a missing username and for lengths 2 and 21; lengths 3 and 20 are accepted. **400** for `"bad name!"`, malformed JSON and no body. **415** for a `text/plain` body. **409** `USERNAME_TAKEN` when the service throws it.
  - `user/CreateUserIT.java` (Testcontainers, real HTTP):
    - creating a user returns **201**, and the row in MySQL has the same values;
    - extra JSON fields such as `"coins": 99999` or `"level": 50` are ignored;
    - a duplicate username returns **409** `USERNAME_TAKEN`, and so does a case variant (`Player_1` after `player_1`);
    - **concurrency:** 20 parallel requests with the same username give exactly one **201** and nineteen **409**s, and one row.

## Contract

`POST /api/v1/users`, from `api-contract.md` endpoint 1:

```http
POST /api/v1/users
Content-Type: application/json

{"username":"player_1"}
```

```http
HTTP/1.1 201 Created
Content-Type: application/json

{"id":1,"username":"player_1","level":1,"coins":5000,"country":"FRANCE"}
```

| Case | Response |
| --- | --- |
| Valid, new username | **201** `UserProgressResponse` |
| `username` missing, shorter than 3, longer than 20, or with a character outside `A–Z a–z 0–9 _` | **400** `VALIDATION_FAILED`, `fieldErrors[0].field = "username"` |
| Body missing or not valid JSON | **400** `VALIDATION_FAILED`, `fieldErrors: []` |
| `Content-Type` other than JSON | **415** `UNSUPPORTED_MEDIA_TYPE` |
| Username already taken | **409** `USERNAME_TAKEN` |

- No `Location` header: there is no `GET /users/{id}` to point to.
- Usernames are not trimmed. A leading or trailing space fails the pattern.

## Concurrency

The one shared-state write here is the username slot. Two parallel requests for the same name must not both succeed.

- **Mechanism:** the `uk_users_username` unique key in MySQL. Only one insert can commit; the other fails with a duplicate-key error, which becomes `USERNAME_TAKEN`.
- No `existsByUsername` check first: it would race, and the key would still be needed as the real guard (Open Question 1).
- **Proof:** the parallel test in `CreateUserIT`.

## Open Questions

All four were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`. Questions 1, 2 and 4 as recommended; Question 3 was left to Claude, which chose the recommended option.

1. **How a taken username is detected.**
   - **Options:**
     - (a) Insert straight away and rely on the `uk_users_username` key. Turn that key's violation into `USERNAME_TAKEN`; let any other violation fail as a 500.
     - (b) Check `existsByUsername` first, then insert.
     - (c) Both: the check for the common case, the key as a backstop.
   - **Recommended:** (a). One round trip, and correct under parallel requests. With (b), two requests can both pass the check and one insert then fails with a 500. (c) adds a query to every request for the same result as (a).
   - **Decided: (a).** Insert straight away; only a `uk_users_username` violation becomes `USERNAME_TAKEN`.
   - **Status:** Decided

2. **Are usernames unique regardless of case?** `users.username` uses MySQL's default collation, `utf8mb4_0900_ai_ci`, which compares case-insensitively.
   - **Options:**
     - (a) Case-insensitive: once `player_1` exists, `Player_1` is taken. The name is stored and shown as typed. No schema change.
     - (b) Case-sensitive: the column gets `COLLATE utf8mb4_bin` in `mysql-db-dump.sql`, so `player_1` and `Player_1` are different users.
   - **Recommended:** (a). Leaderboards show usernames, and names that differ only in case look like the same player to anyone reading them. It's also what the database already does.
   - **Decided: (a), case-insensitive.** No schema change; names are stored and shown as typed.
   - **Status:** Decided

3. **Where the starting values and the country pick live.**
   - **Options:**
     - (a) On the domain types: `User.newPlayer(username, country)` with `STARTING_LEVEL` and `STARTING_COINS`, and `Country.random(RandomGenerator)`.
     - (b) A separate pure rule class, e.g. `NewPlayerRules`, holding both.
     - (c) Inline in `UserService`.
   - **Recommended:** (a). Both are plain Java with no Spring, so they're unit tested without mocks, and each rule sits with the type it shapes. (b) adds a class for two lines; (c) hides the rules in the service, where only a mock-based test can reach them.
   - **Decided: (a)**, by Claude at the user's request: `User.newPlayer` and `Country.random`.
   - **Status:** Decided

4. **How the endpoint is tested.**
   - **Options:**
     - (a) A `@WebMvcTest` for the request validation and error mapping, with the service mocked, plus one `*IT` for the full path, the database and the parallel test.
     - (b) Only the `*IT`, covering every case over real HTTP.
   - **Recommended:** (a). The validation boundaries (lengths 2, 3, 20, 21, the pattern) are mapping logic, which is what `coding-standards.md` allows a slice test for, and they run in a second without Docker. The `*IT` keeps what only MySQL can prove.
   - **Decided: (a).** A `@WebMvcTest` for validation and error mapping, plus `CreateUserIT`.
   - **Status:** Decided

## Out of Scope

- Reading a user (`GET /users/{id}`): not in the brief's requests.
- Changing a username or a country (U3, Non-goals).
- Authentication (project Open Question 17).
- Update level: Phase 05.

## Notes

- Scope: the first real endpoint, CreateUserRequest, from request to row, with its validation and the duplicate-username race.
- Depends on: Phase 02 (the `users` table and `User` entity), Phase 03 (the error shape, `BusinessException`, `VALIDATION_FAILED` and `UNSUPPORTED_MEDIA_TYPE`), Phase 01 (the `RandomGenerator` bean).
- Constraints:
  - The server is authoritative: level, coins and country are never read from the request. `CreateUserRequest` has only `username`, so there is nothing to mass-assign.
  - Randomness only through the injected `RandomGenerator`, so tests pin it.
  - The controller stays thin and never touches the repository. The service returns a DTO, never the entity.
  - `@Transactional` on `createUser`. No new table or column, unless Open Question 2 is decided as (b).
  - Unknown JSON fields are ignored, not rejected: check Jackson 3's default for unknown properties with Context7, and assert it in the `*IT`.
  - The duplicate-key check matches the constraint name `uk_users_username`. MySQL may report it with the table prefix (`users.uk_users_username`); verify against Testcontainers.
  - Look up `@MockitoBean` and the `@WebMvcTest` setup for Boot 4 with Context7.
  - `StatusController` stays untouched.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes.
  - With the stack up (`docker compose up --build -d`), the Phase 04 checks in `context/docs/manual-api-testing.md`:
    - `{"username":"player_1"}` → **201** with level 1, 5,000 coins and one of the five countries;
    - the same username again → **409** `USERNAME_TAKEN`;
    - `"ab"`, 21 characters, `"bad name!"` → **400** with `fieldErrors[0].field = "username"`;
    - `{}`, no body, `{bad json` → **400**; a `text/plain` body → **415**;
    - `"coins": 99999` in the body → ignored, still 5,000;
    - stop the stack afterwards.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation**
  - `@Pattern` has its own message ("may contain only letters, digits and underscores"); the default one echoes the regex.
  - `UsernameTakenException` uses `ErrorCode.USERNAME_TAKEN`'s default message, so the text lives in one place.
  - `@WebMvcTest` loads `GlobalExceptionHandler`, which needs a `Clock`. Review: the fixed clock moved from a nested class in each slice test to a shared `src/test/.../FixedClockConfiguration` (`NOW` = `2026-12-12T10:15:30Z`), now used by `GlobalExceptionHandlerTest` and `UserControllerTest`.
  - Review: `project-overview.md` Open Question 1 now records case-insensitive uniqueness.
  - `UserServiceTest` also covers a violation with no constraint name, which must propagate unchanged.
  - `/feature test` added username cases beyond the spec: leading and trailing spaces, a hyphen and non-ASCII letters (`çağrı_1`) are rejected; `""` reports both broken rules; `Mixed_Case_9`, `___` and `123` are accepted; `CreateUserIT` stores `Player_One` and returns it as typed.
  - `CreateUserIT` shares its context with `GlobalExceptionHandlerIT`, so no extra MySQL container starts.
  - The test-only `ErrorProbeController` is component-scanned into every `@SpringBootTest` context, so `/probe/*` exists in integration tests. It never ships in the jar.
  - A failed duplicate insert still uses up an `AUTO_INCREMENT` value, so ids are unique but can have gaps (InnoDB behaviour).
  - `context/docs/manual-api-testing.md`: the Phase 07 loop used usernames `p1`…`p20`, and `p1`–`p9` fail the 3-character minimum. It now uses `player_$i`. Phase 04 gained a case-variant row.

## History

- Phase 04 — Create User: POST /users, random country, unique username
