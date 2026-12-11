# Phase 01 — Repo & Scaffold

## Status

Complete

## Goals

- `pom.xml`: Spring Boot parent stays at **4.2.0** (Open Question 1), with Boot 4's starters (`spring-boot-starter-webmvc`, `-validation`, and their `-test` starters). No new dependencies: JPA, MySQL and Testcontainers arrive in Phase 02.
- `config/checkstyle/suppressions.xml`: suppress `RegexpSinglelineJava` for `BackendEngineeringCaseStudyApplication.java` only, so the starter's `System.out` banner stays as shipped and Checkstyle passes (Open Question 2). The application class itself is not changed.
- `src/main/java/com/dreamgames/backendengineeringcasestudy/config/AppConfig.java`: a `Clock` bean (`Clock.systemUTC()`) and a `RandomGenerator` bean backed by `new java.util.Random()` (Open Question 7).
- `src/test/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplicationTests.java` renamed to `BackendEngineeringCaseStudyApplicationIT.java` (Open Question 3). Failsafe runs it in `verify`. The `Dockerfile` is not changed.
- `context/coding-standards.md`:
  - `## Stack`: the chosen Spring Boot version, replacing "decided in Phase 01". The MySQL image stays `8.0.28` unless changed.
  - `## Project Rules`: package by feature (Open Question 6); `mysql-db-dump.sql` is the only schema (Open Question 5); no Lombok (Open Question 4); the banner's Checkstyle suppression is the one allowed `System.out` (Open Question 2).
- `./mvnw spotless:apply && ./mvnw verify` passes. It fails today, on the banner.
- `docker compose up --build` builds the image and starts the app. `GET /status` answers `Server is up!`.

## Open Questions

All seven were settled on 2026-12-12, in English and Turkish via `AskUserQuestion`.

1. **Spring Boot version.**
   - **Options:**
     - (a) Keep the template's **4.2.0**: supported, and it already builds with Java 17.
     - (b) The starter's **3.2.1**: closest to what the graders shipped, but its open-source support ended at the end of 2024.
     - (c) The latest **3.5.x**: the last 3.x line.
   - **Recommended:** (a) 4.2.0. **Decided: (a) 4.2.0.** A Java 17 baseline fits the Dockerfile images. Later phases must check Boot 4 APIs with Context7: Jackson 3, the renamed starters and Testcontainers 2 differ from Boot 3 tutorials.
   - **Status:** Decided

2. **The starter's banner** (`System.out.println` × 3 in the application class). Only `StatusController` is marked "don't modify".
   - **Options:**
     - (a) Replace the three lines with one SLF4J `log.info` line carrying the same message.
     - (b) Keep the banner as shipped and suppress Checkstyle for that file.
   - **Recommended:** (a). It follows `coding-standards.md` § Error Handling ("Log with SLF4J. Never `System.out`").
   - **Decided: (b)**, against the recommendation. The banner stays exactly as the starter shipped it, and `suppressions.xml` exempts that one file from the `System.out` check.
   - **Status:** Decided

3. **Tests during the Docker build.** The `Dockerfile` runs `mvn clean package`, which runs unit tests. Once Phase 02 adds a datasource, the `@SpringBootTest` context test needs MySQL and would fail inside the image build.
   - **Options:**
     - (a) Rename it `BackendEngineeringCaseStudyApplicationIT`. Failsafe runs it in `verify` and `package` skips it. Unit tests stay DB-free and keep running in the image build.
     - (b) Add `-DskipTests` to the Dockerfile.
   - **Recommended:** (a). The image build still runs the unit tests, and the starter's Dockerfile stays as shipped.
   - **Decided: (a)**, rename to `…ApplicationIT`.
   - **Status:** Decided

4. **Lombok.** `coding-standards.md` says "No Lombok unless Phase 01 decides otherwise".
   - **Recommended:** No Lombok. **Decided: no Lombok.** Records cover DTOs and value objects, and constructor injection needs no annotations.
   - **Status:** Decided

5. **Schema source.** `coding-standards.md` § Data asks Phase 01 to pick the file or migration tool.
   - **Recommended:** `mysql-db-dump.sql` is the only schema. **Decided: as recommended.** The brief requires the tables there. No Flyway or Liquibase. Hibernate runs with `ddl-auto=validate` from Phase 02 on.
   - **Status:** Decided

6. **Package layout** under `com.dreamgames.backendengineeringcasestudy`.
   - **Recommended:** Package by feature:
     - `user/`, `tournament/`, `leaderboard/`;
     - `common/` for the error shape, exception handler and shared types;
     - `config/` for configuration and the `Clock` and `RandomGenerator` beans;
     - `controller/StatusController` stays exactly where it is.

     Packages are created by the phases that first need them. Phase 01 only adds `config/`.
   - **Decided:** package by feature, as recommended.
   - **Status:** Decided

7. **The `RandomGenerator` bean.** It is a singleton shared by every request thread, but the JDK's default algorithms (`RandomGenerator.getDefault()`, `SplittableRandom`) are **not thread-safe**.
   - **Recommended:** `new java.util.Random()`. **Decided: as recommended.** It is thread-safe (an atomic seed), implements `RandomGenerator`, and tests pin it with `new Random(seed)`. Country assignment draws one number per new user, so contention is negligible.
   - **Status:** Decided

## Out of Scope

- JPA, the datasource, the MySQL connector, Testcontainers, and the Compose healthcheck and `SPRING_DATASOURCE_*` wiring: Phase 02.
- The error shape, `@RestControllerAdvice` and the `/api/v1` base path: Phase 03.
- Any endpoint, entity or table.
- Bumping the Spotless, palantir or Checkstyle versions. They stay at the template's known-good versions unless the chosen Boot version breaks them.

## Notes

- Scope: settle versions and conventions and get `./mvnw verify` green on the starter. Nothing user-facing changes.
- Depends on: none. The 10g starter commit is on `main` (`1e903b7`).
- Constraints:
  - `controller/StatusController.java` stays byte for byte: never modified, moved or reformatted. It's excluded from Spotless.
  - Never call `Instant.now()` or `LocalDate.now()` without the injected `Clock`. That is why the bean is added now.
  - Look up Spring Boot version-specific APIs with Context7, per `ai-interaction.md` § Code Changes.
  - No dead code and no comments narrating the code.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify`: tests, Spotless and Checkstyle all pass.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
  - `docker compose up --build -d`, then `curl -s http://localhost:8080/status` prints `Server is up!`. Stop the stack afterwards.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplication.java`: the application class is unchanged. Startup still prints the starter's banner.
- **Deviations recorded during implementation**
  - Added a `coding-standards.md` Project Rule beyond the four the spec listed: context-loading tests (`@SpringBootTest`) are `*IT`. It turns the Open Question 3 decision into a standing rule, so Phase 02 and later keep the Docker image build DB-free.
  - Added `StatusController` to `suppressions.xml` (all checks, path-anchored), found in review. `coding-standards.md` § Layout says do-not-modify files are suppressed in Checkstyle, so a stricter future check can't fail the build on a file we may not change.
  - Anchored the banner suppression to the path (`[/\\]BackendEngineeringCaseStudyApplication\.java$`) so it can't match another file name. Found in review.
  - Updated `project-overview.md` § Tech Stack to Spring Boot 4.2.0. The spec listed only `coding-standards.md`, which would have left that line out of date.

## History

- Phase 01 — Repo & Scaffold: Boot 4.2.0, Clock/Random beans, verify green
