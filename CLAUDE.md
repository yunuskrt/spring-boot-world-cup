# World Cup — Backend

A Spring Boot REST API for a mobile game: user progress, and a daily country-against-country World Cup tournament with real-time leaderboards.

## Architecture

A single Spring Boot service. MySQL is the record and the only data source (Open Question 9 in `project-overview.md`). One added later would hold only what can be rebuilt.

## Context Files

- @context/project-overview.md
- @context/coding-standards.md
- @context/ai-interaction.md
- @context/current-feature.md
- @context/api-contract.md

@context/todo.md is for developer-side use. **Do not modify the project context based on this file.**

## Commands

- **Run**: `SPRING_DATASOURCE_USERNAME=user SPRING_DATASOURCE_PASSWORD=password ./mvnw spring-boot:run` (http://localhost:8080). Start the DB first with `docker compose up -d mysqldb`. Credentials come only from environment variables.
- **Full stack**: `docker compose up --build`
- **Build + every check**: `./mvnw verify` (unit + integration tests, Spotless check, Checkstyle). Needs Docker running: integration tests use Testcontainers MySQL.
- **Unit tests**: `./mvnw test`, one class: `./mvnw test -Dtest=ClassNameTest`
- **Load measurement**: `./mvnw verify -Pload` runs only `LoadMeasurementIT` (`-Dload.clients=50` for one level). Not part of `./mvnw verify`.
- **Postman**: with the stack up, `npx newman run postman/world-cup.postman_collection.json -e postman/world-cup.postman_environment.json --folder Day --export-environment postman/day.run.json` (00:00–20:00 UTC), then after 20:01 UTC the same day `npx newman run postman/world-cup.postman_collection.json -e postman/day.run.json --folder "After 20:01 UTC"`.
- **Format**: `./mvnw spotless:apply`
- **Lint**: `./mvnw checkstyle:check`

**IMPORTANT:**

- **Do not add 'co-authored by Claude'** to any commit message
- History entries in `current-feature.md` must not exceed 75 characters
- Do not edit `todo.md` unless told to via prompt or skill
- When a phase completes, ask to tick it in `todo.md` in the same commit
- Run `./mvnw spotless:apply` before `./mvnw verify`; never hand-format
- Pure rule classes import nothing from Spring, JPA or I/O
- Never call `Instant.now()` / `LocalDate.now()` directly — use the injected `Clock`
- Never trust a client-supplied value the server can compute
- `StatusController` is never modified, moved or reformatted
- Every MySQL table is created in `mysql-db-dump.sql`
- Any extra data source gets a container in `docker-compose.yml` and its init script in the repo
