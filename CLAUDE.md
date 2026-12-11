# <Project Name> — Backend

<One-line pitch>

## Architecture

A single Spring Boot service. <Database> is the record; <cache, if any> holds only what can be rebuilt.

## Context Files

- @context/project-overview.md
- @context/coding-standards.md
- @context/ai-interaction.md
- @context/current-feature.md
- @context/api-contract.md

@context/todo.md is for developer-side use. **Do not modify the project context based on this file.**

## Commands

- **Run**: `./mvnw spring-boot:run` (http://localhost:8080). Start the DB first with `docker compose up -d <db-service>`.
- **Full stack**: `docker compose up --build`
- **Build + every check**: `./mvnw verify` (unit + integration tests, Spotless check, Checkstyle)
- **Unit tests**: `./mvnw test`, one class: `./mvnw test -Dtest=ClassNameTest`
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
<!-- Project-specific hard rules go here -->
