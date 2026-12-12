# Phase 02 — Persistence & Schema

## Status

Complete

## Goals

- **`pom.xml`:**
  - main: `spring-boot-starter-data-jpa`;
  - runtime: `com.mysql:mysql-connector-j`;
  - test: `spring-boot-testcontainers` and the Testcontainers MySQL and JUnit Jupiter modules.

  Boot 4.2.0 manages the versions. Check the exact artifact names with Context7 (Testcontainers 2 renamed its modules).
- **`mysql-db-dump.sql`:** the starter's `example_table` and its rows are removed (Open Question 4), and the `users` table is added (see Schema).
- **`src/main/java/com/dreamgames/backendengineeringcasestudy/user/`:**
  - `Country.java`: an enum of `TURKEY`, `UNITED_STATES`, `UNITED_KINGDOM`, `FRANCE`, `GERMANY`.
  - `User.java`: a JPA entity mapped to `users`. It has a protected no-arg constructor for JPA, a constructor taking the creation values, getters, and no setters.
  - `UserRepository.java`: `JpaRepository<User, Long>`.
- **`src/main/resources/application.properties`:**
  - `spring.datasource.url`, defaulting to the local Compose MySQL. Username and password come only from `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`; no credentials in the file (Open Question 5).
  - `spring.jpa.hibernate.ddl-auto=validate`
  - `spring.jpa.open-in-view=false`
  - `spring.jpa.properties.hibernate.jdbc.time_zone=UTC`
- **`docker-compose.yml`:**
  - `mysqldb` gets a healthcheck (`mysqladmin ping`).
  - `app` gets `depends_on: mysqldb: condition: service_healthy`, plus `SPRING_DATASOURCE_URL` (`jdbc:mysql://mysqldb:3306/mysql-db`), `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. The values are the starter's existing `user` / `password`.
  - The volume path stays the starter's `/var/lib/case-mysqldb` (Open Question 6).
- **`src/test/java/com/dreamgames/backendengineeringcasestudy/TestcontainersConfiguration.java`:** a `@TestConfiguration(proxyBeanMethods = false)` with a `@ServiceConnection` MySQL container. It uses image `mysql:8.0.28` (as in Compose) and is initialized from `mysql-db-dump.sql`, so every integration test runs against the real schema.
- **`BackendEngineeringCaseStudyApplicationIT`:** imports `TestcontainersConfiguration`. The context now loads only if Hibernate validates the entity against the dump's schema.
- **`src/test/java/com/dreamgames/backendengineeringcasestudy/user/UserRepositoryIT.java`:**
  - saves a `User` and reads it back, with all fields equal and a generated id;
  - a second user with the same username fails with `DataIntegrityViolationException`;
  - the coins and level CHECK constraints reject invalid rows.
- **`CLAUDE.md` § Commands:** the Run command shows the datasource environment variables. A note says `./mvnw verify` needs Docker running, for Testcontainers.
- **`context/project-overview.md`:** Open Questions 1 (username) and 16 (user ID format) become **Decided**, recording the answers given here.

## Schema

`users`, in `mysql-db-dump.sql`, with InnoDB and `utf8mb4`:

| Column | Type | Constraints |
| --- | --- | --- |
| `id` | `BIGINT` | `PRIMARY KEY AUTO_INCREMENT` **(OQ 2)** |
| `username` | `VARCHAR(20)` | `NOT NULL`, `UNIQUE` (unique index `uk_users_username`) **(OQ 1)** |
| `level` | `INT` | `NOT NULL`, `CHECK (level >= 1)` |
| `coins` | `BIGINT` | `NOT NULL`, `CHECK (coins >= 0)` |
| `country` | `VARCHAR(20)` | `NOT NULL`, `CHECK (country IN ('TURKEY','UNITED_STATES','UNITED_KINGDOM','FRANCE','GERMANY'))` **(OQ 3)** |

- `coins` is a `BIGINT` because `api-contract.md` types it `long`.
- The CHECK constraints are a last line of defence. MySQL enforces them from 8.0.16 on. The entry-fee update in Phase 07 must still guard `coins >= 1000` itself.
- No other index is needed yet: lookups are by primary key.
- No timestamps: the brief stores none for users.

## Open Questions

All six were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`, each as recommended. Questions 1 and 2 are `project-overview.md` Open Questions 1 and 16, which the users table can't wait on.

1. **Username** (project OQ 1). The group leaderboard shows one, but the brief never says where it comes from.
   - **Options:**
     - (a) Client-supplied in CreateUserRequest: required, unique, 3–20 characters, `^[A-Za-z0-9_]+$`.
     - (b) Server-generated, e.g. `player_<id>`.
   - **Recommended:** (a), as in `api-contract.md`. **Decided: (a).** The column is `VARCHAR(20) NOT NULL UNIQUE`.
   - **Status:** Decided

2. **User ID format** (project OQ 16).
   - **Options:**
     - (a) `BIGINT AUTO_INCREMENT`, with JPA `GenerationType.IDENTITY`.
     - (b) A UUID stored as `BINARY(16)`.
   - **Recommended:** (a). **Decided: (a).** It's small and fast as a key, and matches the contract's `long` ids. IDENTITY turns off Hibernate's insert batching, but users are created one at a time.
   - **Status:** Decided

3. **How `country` is stored.**
   - **Options:**
     - (a) `VARCHAR(20)` holding the enum name, with a CHECK constraint, mapped with `@Enumerated(EnumType.STRING)`.
     - (b) A MySQL `ENUM(...)` column.
     - (c) An ordinal `TINYINT`.
   - **Recommended:** (a). **Decided: (a).** It's readable in the database and safe if the enum's order ever changes, and Hibernate's `validate` accepts it without a custom column type. Option (b) needs extra mapping to pass validation. Option (c) breaks silently if the enum is reordered.
   - **Status:** Decided

4. **The starter's `example_table`** (created and filled by `mysql-db-dump.sql`).
   - **Options:**
     - (a) Remove it, so the dump holds only this project's tables.
     - (b) Keep it as the starter shipped it.
   - **Recommended:** (a). **Decided: (a), remove it.** The brief asks for "the necessary MySQL table creation queries", and the sample table isn't necessary.
   - **Status:** Decided

5. **Database credentials for a local run.** `coding-standards.md` § Security: "Secrets live in environment variables. Never in the repo or in `application.properties`."
   - **Options:**
     - (a) `application.properties` holds only the URL, defaulting to `jdbc:mysql://localhost:3306/mysql-db`. Username and password come only from `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`: Compose sets them for `app`, and a local `./mvnw spring-boot:run` passes them on the command line.
     - (b) Put defaults (`user` / `password`) in `application.properties`.
   - **Recommended:** (a). **Decided: (a).** It keeps the rule. The values already sit in the starter's `docker-compose.yml`, so (a) adds no new secret to the repo.
   - **Status:** Decided

6. **The MySQL volume path.** The starter mounts the volume at `/var/lib/case-mysqldb`, but MySQL keeps its data in `/var/lib/mysql`, so data never survives a recreated container.
   - **Options:**
     - (a) Keep the starter's path. Every fresh container re-runs `mysql-db-dump.sql`, so schema changes always apply.
     - (b) Fix it to `/var/lib/mysql`. Data persists, but the dump runs only on an empty volume, so schema changes need `docker compose down -v`.
   - **Recommended:** (a) for now. **Decided: (a), keep the starter's path.** Graders start from scratch, and a stale volume would hide dump changes during development. Revisit in Phase 15.
   - **Status:** Decided

## Out of Scope

- Any endpoint, service or DTO for users: Phase 04 (Create User) and Phase 05 (Update Level).
- Tournament, group and participation tables: Phases 06–07.
- The error shape and `@RestControllerAdvice`: Phase 03.
- Redis or any other data source (project Open Question 9).

## Notes

- Scope: wire JPA to MySQL, put the users table in the dump, and prove the entity matches it under `ddl-auto=validate`, both in Testcontainers and in Compose.
- Depends on: Phase 01, for the `Clock` and `RandomGenerator` beans, the `*IT` rule and the dump-only schema rule.
- Constraints:
  - The schema lives only in `mysql-db-dump.sql`. Never `ddl-auto=update` or `create`, not even in tests: tests load the dump into Testcontainers.
  - `@SpringBootTest` classes stay `*IT`, so the Docker image build (`mvn clean package`) never needs a database.
  - No credentials in `application.properties`.
  - `StatusController` stays untouched.
  - The entity has no setters. State changes arrive as domain methods in later phases, with atomic SQL where concurrency applies (Phase 05).
  - Look up Boot 4 / Hibernate 7 / Testcontainers 2 APIs with Context7.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, with Docker running. Both integration tests run against Testcontainers MySQL.
  - `docker compose up --build -d`: `mysqldb` becomes healthy before `app` starts, and `app` starts with no Hibernate validation error.
    - `curl -s http://localhost:8080/status` → `Server is up!`
    - `docker compose exec mysqldb mysql -uuser -ppassword mysql-db -e 'SHOW CREATE TABLE users'` shows the schema above.
    - Stop the stack afterwards.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation**
  - The Testcontainers JUnit Jupiter module was not added. Spring manages the lifecycle of the `@ServiceConnection` container bean, so the module would be an unused dependency.
  - The healthcheck pings over TCP (`mysqladmin ping -h 127.0.0.1 --silent`, every 5s, 20 retries, 10s start period). MySQL's init-time temporary server is socket-only, so a socket ping could report healthy before the dump has run.
  - Testcontainers uses `mysql:8.0.28`, while Compose uses `mysql:8.0.28-oracle`. Same MySQL version, different image variant of the same tag.
  - `UserRepositoryIT` also has `acceptsZeroCoins`, the boundary beside `rejectsNegativeCoins`, per `coding-standards.md` § Testing.

## History

- Phase 02 — Persistence & Schema: users table, validate, Testcontainers
