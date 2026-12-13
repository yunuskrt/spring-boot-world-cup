# Coding Standards

## Stack

- Java 17, matching the starter's Dockerfile images. Spring Boot 4.2.0. Maven wrapper (`./mvnw`).
- Database: MySQL 8.0.28 (the starter's `mysql:8.0.28-oracle` image). It is the only data source: Open Question 9 in `project-overview.md` decided against Redis.
- Runs with Docker Compose: `app` (built from `Dockerfile`) and `mysqldb` (initialized from `mysql-db-dump.sql`).

## Layout

- **Package by feature** under the base package: `user/`, `order/`, … Each feature package holds its controller, service, repository, entities and DTOs. Split into sub-packages only when a feature package grows past ~10 classes.
- `common/` — cross-cutting code: the error shape, the exception handler, shared value types.
- `config/` — `@Configuration` and `@ConfigurationProperties` classes, and the `Clock` and `RandomGenerator` beans.
- **Pure rule classes** (calculations, eligibility, ranking, reward tables, state transitions) are plain Java: no Spring annotations, no repositories, no I/O. They live in their feature package and are unit tested without mocks.
- Files a project marks "do not modify" stay where they are, byte for byte. They're excluded from Spotless and suppressed in Checkstyle.

## Java

- Use `record` for DTOs, requests, responses and value objects. Immutable by default, `final` fields elsewhere.
- Constructor injection only. No `@Autowired` on fields or setters. A single constructor needs no annotation.
- `Optional` only as a return type, never as a field or parameter.
- Enums for closed sets.
- `var` only when the type is obvious from the right-hand side.
- `java.time` only. **Never call `Instant.now()`, `LocalDate.now()` etc. without the injected `Clock`.** Store and compare times in UTC.
- Randomness comes from an injected `RandomGenerator`, so tests can pin it.
- No wildcard imports, no unused imports.
- No Lombok unless Phase 01 decides otherwise. Records cover most of what it would do.

## Controllers and services

- Controllers stay thin: validate, call one service method, return.
- Request bodies are records with Bean Validation annotations, received with `@Valid`. Path and query parameters are validated too.
- Business failures are typed exceptions with an error code, mapped to HTTP in **one** `@RestControllerAdvice`. Every error response has the single shape defined in `api-contract.md`.
- Controllers never touch repositories. Services never return entities to controllers; they return DTOs.
- `@Transactional` goes on public service methods that write, and `readOnly = true` on reads. Never on controllers. No remote calls (HTTP, Redis) inside a DB transaction unless the spec records why.
- Beware self-invocation: a `@Transactional` method called from the same class runs without a transaction.

## Data

- The schema is SQL owned by the repo, in the file or migration tool Phase 01 picks. Hibernate runs with `spring.jpa.hibernate.ddl-auto=validate`. Never `update` or `create` outside tests.
- Index every column that a hot-path `WHERE`, `JOIN` or `ORDER BY` uses.
- No N+1 queries: use fetch joins, projections or batch loading. No unbounded `findAll()` on a table that grows.
- **Concurrency is explicit.** Any state that concurrent requests can change (balances, counters, slots, membership) uses an atomic SQL update, optimistic locking (`@Version`), or a row lock (`SELECT … FOR UPDATE`). The choice is recorded in the phase spec. Never read-modify-write without one of them.
- The relational database is the record. Caches and in-memory state hold only what can be rebuilt from it.

## Comments

- Avoid unnecessary comments; do not add comments to explain each statement written by AI.
- Do not add large Javadoc or block comments that narrate what the code does.
- Code should be self-explanatory through clear naming and structure.
- Add a comment only when it's genuinely necessary (a non-obvious business rule, workaround or edge case): a short single-line `//` comment, at most 75 characters.

## Naming

- Classes and records: PascalCase. Methods and fields: camelCase. Constants: UPPER_SNAKE_CASE. Packages: lowercase.
- Booleans read as assertions: `isActive`, `hasClaimed`, `canEnter`.
- REST paths: plural nouns in kebab-case (`/users/{id}/level-ups`), no verbs unless the action isn't CRUD.
- Tests: `<ClassUnderTest>Test` for unit tests, `<Thing>IT` for integration tests. Test methods describe behaviour in camelCase: `rejectsEntryBelowMinimumLevel`.

## Error Handling

- Handle expected errors explicitly with typed exceptions.
- No empty `catch`, and no `catch (Exception e)` outside the advice boundary.
- Never expose stack traces, SQL, exception class names or internal ids of other users in a response.
- Log with SLF4J. Never `System.out`, `System.err` or `printStackTrace()`. Never log secrets.

## Validation

- Validate every input crossing a boundary: request bodies, path variables, query parameters, configuration (`@ConfigurationProperties` + `@Validated`).
- **The server is authoritative.** Never trust a client-supplied value the server can compute or look up: balances, levels, scores, ranks, rewards, timestamps.

## Testing

- JUnit 5 + AssertJ + Mockito, from `spring-boot-starter-test`.
- Unit tests sit in the mirrored package under `src/test/java`. They start no Spring context and touch no network and no database.
- Pure rule classes have **mandatory** coverage: happy path, every rejection, every boundary (exactly at a limit, one below it, one above it).
- Slice tests (`@WebMvcTest`, `@DataJpaTest`) only when the mapping or the query _is_ the logic.
- Integration tests are `*IT.java`, run by `./mvnw verify`, with Testcontainers for real MySQL. Never against shared data. The one exception is `@Tag("load")` tests, which run only with `./mvnw verify -Pload`.
- Time and randomness are pinned through a fixed `Clock` and a seeded `RandomGenerator`.
- Concurrency-sensitive writes get a test that fires parallel requests and asserts the invariant.

## Code Quality

- No commented-out code, no dead code, no unused variables or imports.
- Methods preferably under 50 lines (Checkstyle `MethodLength`).
- No magic numbers. Use named constants, or configuration properties for tunables.
- Avoid unnecessary abstractions: no interface with a single implementation unless a test needs the seam.
- Never hand-format. Run `./mvnw spotless:apply`.

## Security

- Secrets live in environment variables. Never in the repo or in `application.properties`.
- Don't bind request bodies directly onto entities (mass assignment). Map from a request record.

## Project Rules

- `controller/StatusController.java` is never modified, moved or reformatted. It stays byte for byte as the starter shipped it, and is excluded from Spotless.
- Every MySQL table is created in `mysql-db-dump.sql`. That file is the schema.
- Any data source used alongside MySQL gets its container in `docker-compose.yml` and its init script in the repo.
- Package by feature under `com.dreamgames.backendengineeringcasestudy`:
  - `user/`, `tournament/`, `leaderboard/`, `common/` and `config/`.
  - `controller/StatusController` stays where it is.
  - A package is created by the phase that first needs it.
- `mysql-db-dump.sql` is the only schema source. No Flyway or Liquibase.
- No Lombok.
- `BackendEngineeringCaseStudyApplication`'s three-line `System.out` banner is kept as the starter shipped it. It is the one allowed `System.out`, exempted in `config/checkstyle/suppressions.xml`. Everything else logs with SLF4J.
- Context-loading tests (`@SpringBootTest`) are `*IT`, so the Docker image build (`mvn clean package`) never needs a database.
