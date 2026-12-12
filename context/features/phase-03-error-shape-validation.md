# Phase 03 — Error Shape & Validation

## Status

Complete

## Goals

- **`src/main/java/com/dreamgames/backendengineeringcasestudy/common/ErrorCode.java`:** an enum of error codes. Each code carries its `HttpStatus`. This phase adds only the base codes (Open Question 2):

  | Code | HTTP |
  | --- | --- |
  | `VALIDATION_FAILED` | 400 |
  | `NOT_FOUND` | 404 |
  | `METHOD_NOT_ALLOWED` | 405 |
  | `UNSUPPORTED_MEDIA_TYPE` | 415 (Open Question 4) |
  | `INTERNAL_ERROR` | 500 |

- **`common/ErrorResponse.java`:** a record `ErrorResponse(String code, String message, Instant timestamp, String path, List<FieldError> fieldErrors)`, with a nested record `FieldError(String field, String message)`. Nesting it keeps the contract's name without clashing with Spring's `org.springframework.validation.FieldError`. This is the one error body from `api-contract.md` § Error shape.
- **`common/BusinessException.java`:** an abstract `RuntimeException` holding an `ErrorCode` and a client-safe message. Later phases add one subclass per business failure, e.g. `UserNotFoundException` (Open Question 1).
- **`common/GlobalExceptionHandler.java`:** the one `@RestControllerAdvice` (Open Question 3). It maps every failure to `ErrorResponse`:

  | Failure | Code | `fieldErrors` |
  | --- | --- | --- |
  | `BusinessException` | its own code and status | `[]` |
  | Invalid `@Valid @RequestBody` (`MethodArgumentNotValidException`) | `VALIDATION_FAILED` | one entry per failing field |
  | Invalid path or query value (`HandlerMethodValidationException`, e.g. `@Positive` on `{userId}`) | `VALIDATION_FAILED` | one entry per failing parameter, named after it (`userId`) |
  | A path value of the wrong type (`MethodArgumentTypeMismatchException`, e.g. `abc` for a `long`) | `VALIDATION_FAILED` | one entry for that parameter |
  | Body missing or not valid JSON (`HttpMessageNotReadableException`) | `VALIDATION_FAILED` | `[]` |
  | No endpoint matches (`NoResourceFoundException` / `NoHandlerFoundException`) | `NOT_FOUND` | `[]` |
  | Wrong method (`HttpRequestMethodNotSupportedException`) | `METHOD_NOT_ALLOWED` | `[]` |
  | Wrong `Content-Type` (`HttpMediaTypeNotSupportedException`) | `UNSUPPORTED_MEDIA_TYPE` | `[]` |
  | Any other Spring MVC 4xx | the nearest code for its status (400 → `VALIDATION_FAILED`, 404 → `NOT_FOUND`, 405 → `METHOD_NOT_ALLOWED`, 415 → `UNSUPPORTED_MEDIA_TYPE`) | `[]` |
  | Anything else | `INTERNAL_ERROR` | `[]` |

  - `timestamp` comes from the injected `Clock`. `path` is the request URI.
  - Messages are fixed, client-safe strings. Never pass through an exception's own message from Spring, Jackson or the JDBC driver: those can hold class names, SQL or input fragments.
  - `INTERNAL_ERROR` logs the exception with its stack trace through SLF4J (`error` level). 4xx responses are not logged above `debug`.
- **`context/api-contract.md`:** `UNSUPPORTED_MEDIA_TYPE` (415) added to the error code table (Open Question 4).
- **Tests** (Open Question 5):
  - `src/test/java/com/dreamgames/backendengineeringcasestudy/common/ErrorProbeController.java`: a test-only controller with
    - a `POST` taking a `@Valid @RequestBody` record with one `@NotBlank` field;
    - a `GET /…/{id}` with `@Positive long id`;
    - an endpoint that throws a test `BusinessException` subclass;
    - an endpoint that throws an unexpected `RuntimeException`.
  - `common/GlobalExceptionHandlerTest.java`: a `@WebMvcTest(ErrorProbeController.class)` that imports the advice and a fixed `Clock`. It asserts the status, `code`, exact `timestamp`, `path` and `fieldErrors` for every row of the table above:
    - blank body field, `id` `0` and `abc`, malformed JSON and a missing body;
    - an unknown path, a wrong method and a `text/plain` body;
    - the business exception and the unexpected exception, whose response never contains the exception's own message.
  - `GlobalExceptionHandlerIT.java` (or a test in an existing `*IT`): over real HTTP, `GET /api/v1/does-not-exist` returns **404** with the `NOT_FOUND` body. This proves the shape holds outside MockMvc too.

## Contract

The body, from `api-contract.md` § Error shape:

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed.",
  "timestamp": "2026-12-12T10:15:30Z",
  "path": "/api/v1/users",
  "fieldErrors": [{ "field": "username", "message": "must not be blank" }]
}
```

- `timestamp` serializes as an ISO-8601 UTC string, never as a number. Boot 4 ships Jackson 3; check its date defaults with Context7.
- `fieldErrors` is always present, `[]` when empty, never `null`.
- `/status` is not touched: it has no error shape.

## Open Questions

All five were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`, each as recommended.

1. **The shape of typed exceptions.**
   - **Options:**
     - (a) An abstract `BusinessException(ErrorCode, message)`, with one subclass per failure (`UserNotFoundException`, `InsufficientCoinsException`, …), each fixing its code and message.
     - (b) One concrete `BusinessException`, thrown as `new BusinessException(ErrorCode.USER_NOT_FOUND, "…")`.
   - **Recommended:** (a). Services read as `throw new UserNotFoundException(userId)`, messages live in one place per failure, and tests can assert the type. The advice still handles them all with one method, through the base class.
   - **Decided: (a).** An abstract base class, with one subclass per failure.
   - **Status:** Decided

2. **Which codes `ErrorCode` holds now.** `api-contract.md` lists 18.
   - **Options:**
     - (a) Only the base codes this phase handles (`VALIDATION_FAILED`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `INTERNAL_ERROR`, plus `UNSUPPORTED_MEDIA_TYPE` if Question 4 is decided as recommended). Each later phase adds its own codes with the exception that uses them.
     - (b) All 18 codes now.
   - **Recommended:** (a). `coding-standards.md` forbids dead code, and an unused code can't be tested yet. The contract already reserves the names.
   - **Decided: (a).** Only the base codes, including `UNSUPPORTED_MEDIA_TYPE`.
   - **Status:** Decided

3. **How the advice covers Spring MVC's own exceptions.**
   - **Options:**
     - (a) Extend `ResponseEntityExceptionHandler`. It already catches every standard Spring MVC exception. Override `handleExceptionInternal` to turn each into `ErrorResponse` from its status, and override the validation handlers to fill `fieldErrors`.
     - (b) Write an `@ExceptionHandler` for each exception type listed in Goals, and leave everything else to the `INTERNAL_ERROR` catch-all.
   - **Recommended:** (a). With (b), any Spring 4xx not listed (e.g. a missing request parameter) would turn into a misleading 500. (a) keeps one mapping from status to code, so no Spring exception falls through.
   - **Decided: (a).** Extend `ResponseEntityExceptionHandler`.
   - **Status:** Decided

4. **A request with the wrong `Content-Type`** (e.g. `text/plain` on `POST /users`). The contract has no code for it.
   - **Options:**
     - (a) Add `UNSUPPORTED_MEDIA_TYPE` (HTTP 415) to `ErrorCode` and to `api-contract.md`.
     - (b) Map it to `VALIDATION_FAILED` (400), like a body that isn't valid JSON.
   - **Recommended:** (a). 415 is the status clients and tools expect, and it tells the caller what to fix. It's one row in the contract.
   - **Decided: (a).** `UNSUPPORTED_MEDIA_TYPE` (415) is added to `ErrorCode` and `api-contract.md`.
   - **Status:** Decided

5. **How to test the advice before any real endpoint exists.** Phase 04 adds the first one.
   - **Options:**
     - (a) A test-only `ErrorProbeController` in `src/test`, used by a `@WebMvcTest` slice with a fixed `Clock`, plus one `*IT` call over real HTTP for the 404.
     - (b) Test only the 404 and 405 now, and the validation and business cases when Phases 04–05 add endpoints.
   - **Recommended:** (a). The mapping *is* the logic here, which is when `coding-standards.md` allows a slice test. Every row gets proven now, and nothing test-only ships in the jar.
   - **Decided: (a).** A test-only `ErrorProbeController` with a `@WebMvcTest`, plus one `*IT` for the 404.
   - **Status:** Decided

## Out of Scope

- Any real endpoint, and the codes owned by later phases: `USER_NOT_FOUND`, `USERNAME_TAKEN` (Phase 04), the tournament codes (Phases 06–13).
- Turning `DataIntegrityViolationException` into `USERNAME_TAKEN`: Phase 04, where it first happens.
- Errors that never reach Spring MVC: a URL that Tomcat rejects before dispatch, or a client that refuses JSON (`Accept` without `application/json`, which gets HTTP 406 with no body).
- RFC 7807 `ProblemDetail`: `spring.mvc.problemdetails.enabled` stays off, because the contract defines its own shape.

## Notes

- Scope: one error shape, one advice, the base codes and the typed-exception base class, proven against a test-only controller.
- Depends on: Phase 01, for the `Clock` bean and the `*IT` rule. Phase 02 is not needed by the slice test, but the `*IT` still imports `TestcontainersConfiguration` to start the full context.
- Constraints:
  - One `@RestControllerAdvice`, in `common/`.
  - Records for `ErrorResponse` and `FieldError`.
  - `timestamp` from the injected `Clock`, never `Instant.now()`.
  - No stack traces, SQL, exception class names or raw exception messages in any response.
  - Log with SLF4J only. No `catch (Exception e)` outside the advice.
  - `StatusController` stays untouched.
  - Check the Boot 4 / Spring Framework 7 APIs with Context7: `ResponseEntityExceptionHandler`, `HandlerMethodValidationException`, `NoResourceFoundException`, the `@WebMvcTest` package, and the real-HTTP test client.
  - Path-variable names in `fieldErrors` come from the compiler's `-parameters` flag, which the Boot parent turns on.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes. The slice test runs in `test`, the `*IT` in `verify`.
  - With the stack up (`docker compose up --build -d`):
    - `curl -i localhost:8080/api/v1/nope` → **404**, `{"code":"NOT_FOUND", …, "path":"/api/v1/nope", "fieldErrors":[]}`.
    - `curl -i -X POST localhost:8080/status` → **405** `METHOD_NOT_ALLOWED`. `/status` itself still returns `Server is up!`.
    - Stop the stack afterwards.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation**
  - `ErrorCode` also carries a default message, used for framework errors; business exceptions still pass their own.
  - Spring 4xx errors with no code of their own (e.g. 406) answer with the mapped code's status (400), so every code keeps the one status the contract gives it. Spring 5xx errors map to `INTERNAL_ERROR`.
  - `ErrorProbeController` has one more endpoint, with both `@Positive` and `@Valid @RequestBody`. With method validation, body errors arrive inside `HandlerMethodValidationException`, and the test proves both are reported.
  - `ErrorProbeController` also has a required `@RequestParam` and two `ResponseStatusException` endpoints (409, 503), added by `/feature test`. They prove the "any other Spring 4xx" and 5xx rows, and that the exception's reason never reaches the response.
  - `GlobalExceptionHandlerIT` also checks `POST /status` → 405, which the spec had only as a `curl` step.
  - `GlobalExceptionHandlerIT` runs on a random port, so it starts its own context and a second MySQL container: about 13 s more on `verify`.

## History

- Phase 03 — Error Shape & Validation: one error body, advice, base codes
