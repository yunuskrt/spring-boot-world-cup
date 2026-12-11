# Spring Boot Template Repo — Setup Guide

A step-by-step guide to building a **Spring Boot template repository** that runs the same context-driven Claude Code workflow as [`yunuskrt/lineup-backend`](https://github.com/yunuskrt/lineup-backend) (NestJS).

The guide has three parts:

- **Part 1** analyses the reference repo: what each folder and file does, and how the workflow uses them.
- **Part 2** builds the template, once. You end with a small Spring Boot app, the `context/` folder, the `.claude/` skills and agents, and `CLAUDE.md`, all on GitHub and marked as a template.
- **Part 3** starts a real project from the template. The worked example is the Dream Games *World Cup* case study.

Decisions already taken for this template:

| Decision | Choice |
| --- | --- |
| Reference → target | NestJS → plain Spring Boot (Java) |
| Template contents | A minimal Spring Boot app, plus the workflow (`.claude/`, `context/`, `CLAUDE.md`) |
| Java version | 17 (LTS). It matches the case-study starter and its Dockerfile. |
| GitHub | The github.com website plus plain `git`. No GitHub CLI (`gh`). |
| Formatter / linter | Spotless (palantir-java-format) + Checkstyle, both run by `./mvnw verify` |
| Build tool | Maven with the Maven wrapper. The case-study starter uses Maven too. |

---

# Part 1 — How the reference repo works

## 1.1 Folder structure

Only the parts that drive the workflow are shown:

```text
lineup-backend/
├── CLAUDE.md                      Entry point. Claude Code loads it on startup and,
│                                  through the @-imports, the context files below.
├── .mcp.json                      Project MCP servers (Neon Postgres)
├── .claude/
│   ├── settings.json              Pre-approved tool permissions (lint, test, docs)
│   ├── agents/
│   │   ├── code-scanner.md        Subagent: security, performance and quality scan
│   │   └── refactor-scanner.md    Subagent: DRY and extraction scan
│   └── skills/
│       ├── todo/                  /todo current|done|remaining|list|spec
│       │   ├── SKILL.md
│       │   └── actions/{current,done,remaining,list,spec}.md
│       ├── feature/               /feature load|start|review|test|explain|complete
│       │   ├── SKILL.md
│       │   └── actions/{load,start,review,test,explain,complete}.md
│       ├── research/SKILL.md      /research <name>: writes docs, never code
│       └── cleanup/SKILL.md       /cleanup check|run: housekeeping report and fixes
└── context/
    ├── README.md                  Index: which files load on startup, which on demand
    ├── project-overview.md        The product spec (the "what")
    ├── coding-standards.md        Shared code rules (all four Lineup repos)
    ├── coding-standards-backend.md  NestJS rules; wins any conflict
    ├── ai-interaction.md          How Claude works: workflow, branches, commits, "specs track reality"
    ├── current-feature.md         The phase being built right now, plus an append-only History
    ├── todo.md                    Ordered phase checklist. Line order = build order.
    ├── api-contract.md            REST calls, payloads and error codes
    ├── mock-to-backend-map.md     Lineup-specific: web mock → backend phase
    ├── monetization.md            Lineup-specific: free vs Pro
    ├── docs/                      Reference docs (setup guides, build order, provider notes)
    ├── features/                  One spec per phase: phase-b<NN>-<kebab>.md (split: b13a, b13b)
    ├── fixes/                     Specs for fixes to work already built, outside todo.md
    └── research/                  Inputs for /research; created on first use
```

## 1.2 The three kinds of context

| Kind | Files | Who writes it | Changes how often |
| --- | --- | --- | --- |
| **Spec**: what to build | `project-overview.md`, `api-contract.md` | You, with Claude, at project start | Rarely. Every change is deliberate. |
| **Rules**: how to build | `coding-standards*.md`, `ai-interaction.md`, `CLAUDE.md` | You, at project start, then refined | When a phase settles a convention |
| **State**: where we are | `todo.md`, `current-feature.md`, `features/*.md` | The `/todo` and `/feature` skills | Every phase |

`CLAUDE.md` @-imports the spec and the rules, so they're in Claude's memory on every turn. Phase specs, `docs/` and `fixes/` are read only when a skill or a spec points at them. That keeps the startup context small.

## 1.3 The per-phase workflow

```text
/todo current        → names the current phase: the first "- [ ]" line in todo.md
/todo spec           → writes context/features/phase-<NN>-<title>.md (splits big phases)
                       ✋ you read and edit the spec, and settle its Open Questions
/feature load <spec> → copies the spec into current-feature.md (Status: Not Started)
/feature start       → creates feature/<name>, sets In Progress, implements goal by goal
/feature test        → adds unit tests where there is real logic, runs the suite
/feature review      → checks ✅ goals met, ❌ missing, ⚠️ quality, 🚫 scope creep
/todo done           → ticks the phase in todo.md, after a "remaining" check
/feature complete    → resets current-feature.md, appends History, commits, merges, pushes
```

> The reference repo's README runs `review` before `test`. This guide uses your order, `test` before `review`, so the review also sees the tests.

The rules that make it work. Every one of them carries over to Spring:

1. **`todo.md` is the single source of progress.** Checkboxes are only `[ ]` or `[x]`. A partly done phase gets a 🟡 marker after the box, never `[~]`. Completed phases sit at the top.
2. **A phase spec is a contract with Open Questions.** `/todo spec` writes the spec. You answer its Open Questions *before* `/feature start`.
3. **Specs track reality** (`ai-interaction.md`). When the build departs from the spec, Claude records a bullet under *Deviations recorded during implementation* in the same turn. The original goals are never rewritten.
4. **History is append-only, one line per phase, at most 75 characters.**
5. **Nothing is committed without permission or with a failing build.** No "Co-authored by Claude" lines.
6. **Scope discipline.** No features outside the spec, no unrelated refactors, stop after 2–3 failed attempts and explain.
7. **A pure core.** In Lineup, `src/game/` imports nothing from NestJS or Prisma and is fully unit tested. Spring gets the same rule for pure business-rule classes.

## 1.4 What carries over, and what changes

| Lineup (NestJS) | Spring Boot template |
| --- | --- |
| `npm run start:dev` / `build` / `test` / `lint` / `format` | `./mvnw spring-boot:run` / `verify` / `test` / `checkstyle:check` / `spotless:apply` |
| Prettier + oxlint | Spotless (palantir-java-format) + Checkstyle |
| Vitest, `*.spec.ts` next to the code | JUnit 5 + AssertJ + Mockito, `*Test.java` in the mirrored package under `src/test/java` |
| `test/*.e2e-spec.ts` | `*IT.java` run by Failsafe in `./mvnw verify`, with Testcontainers where a DB is needed |
| Zod schemas in `src/contract/` | Java `record` DTOs + Bean Validation (`jakarta.validation`) + `@Valid` |
| Zod env schema, fail fast at boot | `@ConfigurationProperties` + `@Validated` |
| Prisma + migrations | Spring Data JPA, `ddl-auto=validate`, schema as SQL in the repo |
| `src/game/` pure, no Nest or Prisma | Pure rule classes: no Spring annotations, no repositories, no I/O |
| `{ success, data \| error }` envelope + exception filter | One error shape from a `@RestControllerAdvice`, defined in `api-contract.md` |
| `common/clock.ts`, `common/random.ts` | An injected `java.time.Clock` and `java.util.random.RandomGenerator` |
| `@/` import alias | Not needed. Rule instead: no wildcard imports. |
| Swagger at `/docs` | Optional: springdoc-openapi. A Postman collection is often the deliverable instead. |
| Neon MCP | None by default. The DB runs locally in Docker Compose. |
| `coding-standards.md` + `coding-standards-backend.md` (four repos) | One `coding-standards.md`. It's a single repo. |
| "Working Across Repos" section, `PROTOCOL_VERSION` | Dropped. Single repo. |
| `mock-to-backend-map.md`, `monetization.md` | Dropped: Lineup-specific. |
| Phase files `phase-b<NN>-…` | `phase-<NN>-…` (split: `phase-07a-…`, `phase-07b-…`) |

---

# Part 2 — Build the template (once)

## Before you start

| Need | Check | Notes |
| --- | --- | --- |
| JDK 17 (LTS) | `java --version` | The template targets 17, like the case-study starter. |
| Docker Desktop, **running** | `docker info` | The **Server:** section must show details, not `Cannot connect to the Docker daemon`. If it does, start Docker with `open -a Docker` and wait for the whale icon to settle. Needed for the DB and for Testcontainers. |
| Git and a GitHub account | `git --version` | You create repos on github.com. If `git push` asks for a password, use a personal access token (Settings → Developer settings) or an SSH remote. |
| Claude Code | `claude --version` | |
| Context7 connector | — | Enabled in claude.ai. The template pre-approves its two tools. |

No Maven install is needed. The wrapper (`./mvnw`) downloads it.

You don't need the reference repo either. Every file you create appears in this guide in full, under a heading with its exact path. Create the file at that path and paste the content as it is.

Directory layout used below:

```text
~/dev/
└── spring-boot-template/    you create this
```

---

## Step 1 — Generate the skeleton

Use Spring Initializr. Leave `bootVersion` out so you get the current stable release:

```bash
cd ~/dev
curl -s https://start.spring.io/starter.zip \
  -d type=maven-project -d language=java -d javaVersion=17 \
  -d groupId=com.example -d artifactId=spring-boot-template \
  -d name=spring-boot-template -d packageName=com.example.template \
  -d dependencies=web,validation \
  -o template.zip
unzip template.zip -d spring-boot-template && rm template.zip
cd spring-boot-template
./mvnw -q verify
```

**Keep the dependencies to `web` and `validation`.** JPA, MySQL, Redis and the rest belong to each project's own phases. A template with JPA but no datasource fails to start.

---

## Step 2 — Create the git repo

1. On github.com, click **New repository**, name it `spring-boot-template` and make it **Private**. Leave README, .gitignore and license **unchecked**, so the repo starts empty.
2. Then, from `spring-boot-template/`:

```bash
git init -b main
git add -A
git commit -m "chore: scaffold Spring Boot app"
git remote add origin https://github.com/<your-user>/spring-boot-template.git
git push -u origin main
```

---

## Step 3 — Add Spotless, Checkstyle and Failsafe

### 3a. `pom.xml`

Add to `<properties>`:

```xml
<!-- Known-good versions when this guide was written. Bump to the latest
     (`./mvnw versions:display-plugin-updates`) and re-run `./mvnw verify`. -->
<spotless.version>3.2.0</spotless.version>
<palantir-java-format.version>2.89.0</palantir-java-format.version>
<maven-checkstyle-plugin.version>3.6.0</maven-checkstyle-plugin.version>
<checkstyle.version>12.3.0</checkstyle.version>
```

Add to `<build><plugins>`, next to `spring-boot-maven-plugin`:

```xml
<plugin>
  <groupId>com.diffplug.spotless</groupId>
  <artifactId>spotless-maven-plugin</artifactId>
  <version>${spotless.version}</version>
  <configuration>
    <java>
      <palantirJavaFormat>
        <version>${palantir-java-format.version}</version>
      </palantirJavaFormat>
      <removeUnusedImports/>
      <formatAnnotations/>
      <!-- Projects add <excludes> here for files they must not touch -->
    </java>
  </configuration>
  <executions>
    <execution>
      <goals><goal>check</goal></goals>
    </execution>
  </executions>
</plugin>

<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-checkstyle-plugin</artifactId>
  <version>${maven-checkstyle-plugin.version}</version>
  <dependencies>
    <dependency>
      <groupId>com.puppycrawl.tools</groupId>
      <artifactId>checkstyle</artifactId>
      <version>${checkstyle.version}</version>
    </dependency>
  </dependencies>
  <configuration>
    <configLocation>config/checkstyle/checkstyle.xml</configLocation>
    <suppressionsLocation>config/checkstyle/suppressions.xml</suppressionsLocation>
    <consoleOutput>true</consoleOutput>
    <failOnViolation>true</failOnViolation>
    <violationSeverity>warning</violationSeverity>
    <includeTestSourceDirectory>false</includeTestSourceDirectory>
  </configuration>
  <executions>
    <execution>
      <id>checkstyle-verify</id>
      <phase>verify</phase>
      <goals><goal>check</goal></goals>
    </execution>
  </executions>
</plugin>

<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-failsafe-plugin</artifactId>
  <executions>
    <execution>
      <goals>
        <goal>integration-test</goal>
        <goal>verify</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

Why each one:

- **The Checkstyle configuration sits at plugin level, not inside the execution.** That way `./mvnw checkstyle:check` works from the command line too, the equivalent of `npm run lint`.
- **Checkstyle has its own `checkstyle` dependency.** The version bundled with the plugin is old and can't parse recent Java syntax (records, pattern switches).
- **Spotless `check` binds to `verify` by default.** So `./mvnw verify` is the single "build passes" gate: compile, unit tests, integration tests, format check and lint.
- **Failsafe's version is managed by the Spring Boot parent.** It runs `*IT.java` during `verify`.

### 3b. `config/checkstyle/checkstyle.xml`

Palantir handles all formatting, so Checkstyle checks **only things a formatter can't fix**. The bundled `google_checks.xml` would fight palantir over indentation, so don't use it.

```xml
<?xml version="1.0"?>
<!DOCTYPE module PUBLIC
  "-//Checkstyle//DTD Checkstyle Configuration 1.3//EN"
  "https://checkstyle.org/dtds/configuration_1_3.dtd">
<module name="Checker">
  <property name="severity" value="error"/>
  <module name="SuppressWarningsFilter"/>

  <module name="TreeWalker">
    <module name="SuppressWarningsHolder"/>

    <!-- Imports -->
    <module name="AvoidStarImport"/>
    <module name="UnusedImports"/>
    <module name="RedundantImport"/>

    <!-- Naming -->
    <module name="PackageName"/>
    <module name="TypeName"/>
    <module name="MethodName"/>
    <module name="MemberName"/>
    <module name="ParameterName"/>
    <module name="LocalVariableName"/>
    <module name="ConstantName"/>

    <!-- Size -->
    <module name="MethodLength">
      <property name="max" value="50"/>
      <property name="countEmpty" value="false"/>
    </module>
    <module name="ParameterNumber">
      <property name="max" value="6"/>
    </module>

    <!-- Correctness and clarity -->
    <module name="MagicNumber">
      <property name="ignoreHashCodeMethod" value="true"/>
      <property name="ignoreAnnotation" value="true"/>
      <property name="ignoreFieldDeclaration" value="true"/>
    </module>
    <module name="EmptyBlock"/>
    <module name="EmptyCatchBlock"/>
    <module name="EqualsHashCode"/>
    <module name="StringLiteralEquality"/>
    <module name="SimplifyBooleanExpression"/>
    <module name="SimplifyBooleanReturn"/>
    <module name="OneStatementPerLine"/>
    <module name="MultipleVariableDeclarations"/>
    <module name="NeedBraces"/>

    <!-- Logging: SLF4J only -->
    <module name="RegexpSinglelineJava">
      <property name="format" value="System\.(out|err)\.print|\.printStackTrace\(\)"/>
      <property name="ignoreComments" value="true"/>
      <property name="message" value="Use an SLF4J logger, not System.out/err or printStackTrace"/>
    </module>
  </module>
</module>
```

### 3c. `config/checkstyle/suppressions.xml`

It starts empty. Projects use it for files they must not change, such as a provided starter class:

```xml
<?xml version="1.0"?>
<!DOCTYPE suppressions PUBLIC
  "-//Checkstyle//DTD SuppressionFilter Configuration 1.2//EN"
  "https://checkstyle.org/dtds/suppressions_1_2.dtd">
<suppressions>
</suppressions>
```

### 3d. `.gitignore`

Append to the file Initializr generated:

```text
# Local
.env
.env.*
!.env.example
.DS_Store
__MACOSX/
.claude/settings.local.json
```

### 3e. Prove the tooling works

```bash
./mvnw spotless:apply
./mvnw verify                      # must pass
```

Then check that each gate actually bites:

1. Add `System.out.println("x");` to the application class. `./mvnw checkstyle:check` fails. Remove the line.
2. Break the indentation of one line. `./mvnw spotless:check` fails, and `./mvnw spotless:apply` fixes it.

---

## Step 4 — Write the `context/` files

```bash
mkdir -p context/docs context/features context/fixes
touch context/features/.gitkeep context/fixes/.gitkeep
```

| File | In the template | Filled per project |
| --- | --- | --- |
| `README.md` | ✅ final | — |
| `ai-interaction.md` | ✅ final | Rarely |
| `coding-standards.md` | ✅ final, with a Stack section to fill | Stack + project rules |
| `current-feature.md` | ✅ empty | By `/feature` |
| `project-overview.md` | Skeleton with placeholders | ✅ from the project spec |
| `api-contract.md` | Skeleton with placeholders | ✅ from the project spec |
| `todo.md` | Phase 01 only | ✅ all phases |
| `docs/template-setup.md` | ✅ this guide | — |

### 4a. `context/README.md`

```markdown
# Context

These are the context files referenced by `CLAUDE.md` in the repo root. The files listed first are loaded into the AI's memory on startup. Everything else is read on demand, via commands like `/feature` and `/todo`, or when a phase spec points at it.

Loaded on startup:

- `project-overview.md` - Full project spec: domain rules, features, data, tech stack, hard constraints, open questions
- `coding-standards.md` - Java and Spring Boot conventions, patterns and rules for this repo
- `ai-interaction.md` - Workflow and communication guidelines for working with the AI
- `current-feature.md` - Living document tracking the feature currently being worked on, plus the history of completed ones
- `api-contract.md` - Every endpoint: method, path, request, response, error codes. The controllers must match it.
- `todo.md` - Ordered roadmap of build phases, used with the `/todo` command

Read on demand:

- `docs/` - Reference docs: the original project brief, setup guides, library and design notes
- `features/` - Phase spec files used with the `/feature` command, named `phase-<NN>-<kebab-title>.md` (split specs add a letter: `phase-07a-…`)
- `fixes/` - Fix spec files used with `/feature load`, shaped like `features/`. They correct or reshape work already built, outside the `todo.md` phases
- `research/` - Research files used with the `/research` command; created the first time `/research` runs

Workflow per phase: `/todo current` → `/todo spec` → `/feature load <spec>` → `/feature start` → `/feature test` → `/feature review` → `/todo done` → `/feature complete`.
```

### 4b. `context/ai-interaction.md`

This is adapted from the reference. "Working Across Repos" is gone, and the Test step is Spring-specific. "Specs Track Reality" is unchanged.

```markdown
# AI Interaction Guidelines

## Communication

- Be concise and direct
- Explain non-obvious decisions briefly
- Ask before large refactors or architectural changes
- Don't add features not in the project spec
- Never delete files without clarification

## Workflow

This is the common workflow that we will use for every single feature/fix:

1. **Document** - Document the feature in @context/current-feature.md.
2. **Branch** - Create new branch for feature, fix, etc
3. **Implement** - Implement the feature/fix that I create in @context/current-feature.md
4. **Test** - Verify it actually works, then run the build and fix any errors:
   - `./mvnw spotless:apply`, then `./mvnw verify` (unit tests, integration tests, Spotless check, Checkstyle)
   - Start the stack (`docker compose up --build`, or the DB in Compose and `./mvnw spring-boot:run`) and call the endpoint with `curl` or the Postman collection: the happy path and every documented error
   - For concurrency-sensitive writes, prove the invariant under parallel requests (a test with an `ExecutorService`, or a parallel `curl` loop)
5. **Iterate** - Iterate and change things if needed
6. **Commit** - Only after build passes and everything works
7. **Merge** - Merge to main
8. **Delete Branch** - Delete branch after merge
9. **Review** - Review AI-generated code periodically and on demand.
10. Mark as completed in @context/current-feature.md and add to history

Do NOT commit without permission and until the build passes. If build fails, fix the issues first.

### Specs Track Reality

A spec is a record of what was built, not only a plan for it. **Whenever implementation, review or testing departs from the spec, update the spec file in `context/features/` or `context/fixes/` — and `current-feature.md` while it holds that spec — in the same turn the deviation is made.** Never leave the spec describing something that was not built.

This covers:

- A goal implemented differently than written, or solved by a different mechanism
- A goal dropped, deferred to a later phase, or added because the phase was unbuildable without it
- A dependency, version or tool swapped for another, and why
- A tuned value the spec asked to have recorded — thresholds, timings, limits, pool sizes
- A constraint that turned out to conflict with another, and which one won

Record it as a short bullet under `## Notes`, headed **Deviations recorded during implementation**, naming what changed and the reason in one line. A deviation is not a failure — an unrecorded one is, because the next phase reads the spec and not the diff.

Do not rewrite the original goals to match what happened. The goal stays as written and the deviation sits beside it, so the gap between intent and outcome stays visible.

## Branching

We will create a new branch for every feature/fix. Name branch **feature/[feature]** or **fix/[fix]**, etc. Ask to delete the branch once merged.

## Commits

- Ask before committing (don't auto-commit)
- Use conventional commit messages (feat:, fix:, chore:, test:, docs:, refactor:)
- Keep commits focused (one feature/fix per commit)
- Never put "Generated With Claude" or a "Co-authored-by: Claude" line in the commit messages

## When Stuck

- If something isn't working after 2-3 attempts, stop and explain the issue
- Don't keep trying random fixes
- Ask for clarification if requirements are unclear

## Code Changes

- Make minimal changes to accomplish the task
- Don't refactor unrelated code unless asked
- Don't add "nice to have" features
- Preserve existing patterns in the codebase
- Look up library APIs with Context7 before writing code against them; don't rely on memory for Spring Boot version-specific APIs

## Code Review

Review AI-generated code periodically, especially for:

- Security (input validation, trusting client-supplied values)
- Performance (N+1 queries, missing indexes, work inside transactions)
- Concurrency (read-modify-write races, lost updates, double spends)
- Logic errors (edge cases, time boundaries, ties)
- Patterns (matches existing codebase?)
```

### 4c. `context/coding-standards.md`

One file. It merges the reference's shared and backend files and replaces the TypeScript rules with Java and Spring ones.

```markdown
# Coding Standards

## Stack

<!-- Filled in by Phase 01 of each project -->

- Java <version>, Spring Boot <version>, Maven wrapper (`./mvnw`)
- Database: <MySQL version>; other data sources: <none | Redis version>
- Runs with Docker Compose: <services>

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
- Slice tests (`@WebMvcTest`, `@DataJpaTest`) only when the mapping or the query *is* the logic.
- Integration tests are `*IT.java`, run by `./mvnw verify`, with Testcontainers for real MySQL or Redis. Never against shared data.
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

<!-- Project-specific hard rules, filled in per project -->
```

### 4d. `context/current-feature.md`

```markdown
# Current Feature

<!-- Feature Name -->

## Status

<!-- Not Started|In Progress|Complete -->

Not Started

## Goals

<!-- Goals & requirements -->

## Notes

<!-- Any extra notes -->

## History

<!-- Keep this updated. Earliest to latest -->
```

### 4e. `context/project-overview.md` (skeleton)

```markdown
## <Project Name> — Specifications

<One-line pitch>

---

## 📌 Core Idea

<!-- What the service does and for whom, in a short paragraph -->

## 🧩 Domain Rules

<!-- Every number and rule from the brief, exactly as written. One bullet per rule. -->

## ✨ Features

### A) <Feature>

<!-- Behaviour, inputs, outputs, edge cases -->

## 🔌 API

See `api-contract.md` for every endpoint. This section only lists the flows the API serves.

## 🗄️ Data

<!-- Entities and their relations; what lives in the database and what lives in a cache -->

## ⚡ Concurrency & Performance

<!-- The load assumptions and every race the design must survive -->

## 🛠️ Tech Stack

<!-- Java, Spring Boot, database, cache, Docker -->

## 🚫 Hard Constraints

<!-- Rules that must never be broken (e.g. a file not to modify, a submission format) -->

## 📦 Deliverables

<!-- What gets submitted and in what form -->

## ❓ Open Questions

<!-- Anything the brief leaves undecided, each with a recommended answer and a status: Open | Decided -->

## 🙅 Non-goals

<!-- What is explicitly out of scope -->
```

### 4f. `context/api-contract.md` (skeleton)

```markdown
# API Contract

The controllers must match this file. When implementation changes an endpoint, update this file in the same turn (`ai-interaction.md` § Specs Track Reality).

## Conventions

- Base path: `/<prefix>`
- Content type: `application/json`
- Times: ISO-8601 UTC strings

## Error shape

<!-- One JSON shape for every error, e.g.:
{ "code": "INSUFFICIENT_BALANCE", "message": "...", "timestamp": "..." } -->

| Code | HTTP | When |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | A body, path or query value fails validation |
| `NOT_FOUND` | 404 | |

## Endpoints

| # | Brief name | Method | Path | Request | Response | Errors |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | | | | | | |

## Shapes

<!-- One table per request/response record: field, type, constraints -->
```

### 4g. `context/todo.md` (template)

```markdown
# <Project> — Build Phases

Line order is build order; the current phase is the first `- [ ]` line.

Workflow per phase: `/todo current` → `/todo spec` → `/feature load <spec>` → `/feature start` → `/feature test` → `/feature review` → `/todo done` → `/feature complete`.

This todo file is for developer-side use.

## Phases

- [ ] **Phase 01 — Repo & Scaffold**: Settle versions, tooling, package layout and project files.

---

## Deferred

Not phases yet — promoted into the list above only when scoped.
```

### 4h. `context/docs/template-setup.md`

Copy this guide file (`spring-boot-template-setup.md`) to `context/docs/template-setup.md`, so the template carries its own instructions, as `context/docs/backend-repo-setup.md` does in the reference.

---

## Step 5 — Write `CLAUDE.md` at the repo root

```markdown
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
```

---

## Step 6 — Write the `.claude/` folder

Every file Claude Code needs is written out in full below. Create each file at the path in its heading and paste the content as it is. You don't need the reference repo.

Leave out `.mcp.json`: the reference used it for Neon Postgres, and this template has no MCP server of its own.

Create the folders first:

```bash
mkdir -p .claude/agents
mkdir -p .claude/skills/feature/actions
mkdir -p .claude/skills/todo/actions
mkdir -p .claude/skills/research
mkdir -p .claude/skills/cleanup
```

When you're done, `.claude/` looks like this:

```text
.claude/
├── settings.json
├── agents/
│   ├── README.md
│   ├── code-scanner.md
│   └── refactor-scanner.md
└── skills/
    ├── README.md
    ├── feature/
    │   ├── SKILL.md
    │   └── actions/
    │       ├── load.md
    │       ├── start.md
    │       ├── test.md
    │       ├── review.md
    │       ├── explain.md
    │       └── complete.md
    ├── todo/
    │   ├── SKILL.md
    │   └── actions/
    │       ├── current.md
    │       ├── done.md
    │       ├── remaining.md
    │       ├── list.md
    │       └── spec.md
    ├── research/
    │   └── SKILL.md
    └── cleanup/
        └── SKILL.md
```

---

### 6a. `.claude/settings.json`

```json
{
  "permissions": {
    "allow": [
      "mcp__claude_ai_Context7__resolve-library-id",
      "mcp__claude_ai_Context7__query-docs",
      "Bash(./mvnw *)",
      "Bash(docker compose ps*)",
      "Bash(docker compose logs *)",
      "Bash(git status*)",
      "Bash(git diff *)",
      "Bash(git log *)",
      "Bash(curl -s http://localhost:8080/*)"
    ]
  }
}
```

Commits, merges, pushes and `docker compose up`/`down` are left out on purpose. Claude Code asks for them each time, which backs the "ask before committing" rule.

---

### 6b. Skills index

#### `.claude/skills/README.md`

```markdown
# Skills

Custom Claude Code skills (slash commands) for this repo. Each skill has its own subfolder with a `SKILL.md` file.

- `feature/` - Main workflow command for loading, starting, testing, reviewing, explaining and completing features
- `todo/` - Tracks build phases in `context/todo.md` - current phase, marking done, remaining work, reordering and writing phase specs
- `research/` - Generates documentation from research spec files into `context/docs/`
- `cleanup/` - Runs housekeeping tasks like finding unused imports, stale TODOs and orphaned files
```

---

### 6c. The `/feature` skill

#### `.claude/skills/feature/SKILL.md`

```markdown
---
name: feature
description: Manage current feature workflow - load, start, test, review, explain or complete
argument-hint: load|start|test|review|explain|complete
---

# Feature Workflow

Manages the full lifecycle of a feature from spec to merge.

## Working File

@context/current-feature.md

### File Structure

current-feature.md has these sections:

- `# Current Feature` - H1 heading with feature name when active
- `## Status` - Not Started | In Progress | Complete
- `## Goals` - Bullet points of what success looks like
- `## Notes` - Additional context, constraints, or details from spec
- `## History` - Completed features (append only)

## Task

Execute the requested action: $ARGUMENTS

| Action     | Description                                                     |
| ---------- | --------------------------------------------------------------- |
| `load`     | Load a feature spec or inline description                       |
| `start`    | Begin implementation, create branch                             |
| `test`     | Add unit tests for testable logic in services and rule classes  |
| `review`   | Check goals met, code quality, concurrency and scope            |
| `explain`  | Document what changed and why                                   |
| `complete` | Verify, commit, merge, push, reset                              |

See [actions/](actions/) for detailed instructions.

If no action provided, explain the available options.
```

#### `.claude/skills/feature/actions/load.md`

```markdown
# Load Action

1. Check $ARGUMENTS (after "load"):
   - If it looks like a filename (single word, no spaces): Look for `context/features/{name}.md` OR `context/fixes/{name}.md`
   - If it's multiple words: Use as inline feature description, generate goals
   - If empty: Error - "load" requires a spec filename or feature description

2. Update current-feature.md:
   - Update H1 heading to include feature name (e.g., `# Current Feature: Create User`)
   - Write goals as bullet points under ## Goals
   - Write any additional notes/context under ## Notes
   - Set Status to "Not Started"

3. Confirm spec loaded and show the feature summary
```

#### `.claude/skills/feature/actions/start.md`

```markdown
# Start Action

1. Read current-feature.md - verify Goals are populated
2. If empty, error: "Run /feature load first"
3. Set Status to "In Progress"
4. Create and checkout the branch (derive name from H1 heading): `fix/<name>` when the loaded spec lives in `context/fixes/`, otherwise `feature/<name>`
5. List the goals, then implement them one by one
```

#### `.claude/skills/feature/actions/test.md`

```markdown
# Test Action

1. Read current-feature.md to understand what was implemented
2. Identify the services, pure rule classes and utilities added or modified for this feature
3. Check whether tests already exist for them (same package under `src/test/java`)
4. For code without tests that has testable logic, write tests:
   - Unit tests with JUnit 5 + AssertJ, named `<ClassUnderTest>Test`, in the mirrored package
   - Pure rule classes: no mocks, no Spring context. Cover the happy path, every rejection and every boundary
   - Services: Mockito only at collaborator boundaries (repositories, clients). Pin time with a fixed `Clock` and randomness with a seeded `RandomGenerator`
   - `@WebMvcTest` only when request mapping, validation or the error shape is part of this feature
   - `*IT` integration tests with Testcontainers when the logic lives in SQL (atomic updates, locking, custom queries) or the feature has a concurrency invariant; assert the invariant under parallel calls
   - Do not write tests just to write them. Use your best judgement
5. Run `./mvnw spotless:apply`, then `./mvnw verify`, and fix failures
6. Report which classes and methods of the feature are covered, and what is deliberately left untested and why
```

#### `.claude/skills/feature/actions/review.md`

```markdown
# Review Action

1. Read current-feature.md to understand the goals
2. Review all code changes made for this feature (`git diff main`)
3. Check for:
   - ✅ Goals met
   - ❌ Goals missing or incomplete
   - ⚠️ Code quality issues or bugs, against `context/coding-standards.md`
   - ⚡ Concurrency: every shared-state write has an atomic update, version or lock; no read-modify-write races
   - 🕐 Time: no `now()` without the injected `Clock`; boundaries are inclusive or exclusive exactly as the spec says
   - 📜 Contract: endpoints, shapes and error codes match `context/api-contract.md`
   - 📝 Deviations: every departure from the spec is recorded under Notes
   - 🚫 Scope creep (code beyond goals)
4. Confirm `./mvnw verify` passes
5. Final verdict: Ready to complete or needs changes
```

#### `.claude/skills/feature/actions/explain.md`

```markdown
# Explain Action

1. Read current-feature.md to understand what was implemented
2. Run `git diff main --name-only` to get list of files changed
3. For each file created or modified:
   - Show the file path
   - Give a 1-2 sentence explanation of what it does / what changed
   - Highlight any key classes, methods, annotations or patterns used
4. End with a brief summary of how the pieces fit together

## Output Format

## Files Changed

**src/main/java/.../SomeService.java** (new)
Brief explanation of what this file does and why it was added.

**src/main/java/.../OtherController.java** (modified)
What changed and why.

## How It All Connects

Brief summary of the request/data flow between these files.
```

#### `.claude/skills/feature/actions/complete.md`

```markdown
# Complete Action

1. Run `./mvnw verify`. If it fails, stop and report — do not commit
2. Reset current-feature.md:
   - Change H1 back to `# Current Feature`
   - Clear Goals and Notes sections (keep placeholder comments)
   - Add feature summary to the END of History (max 75 characters)
3. Stage all changes and commit with a descriptive conventional message
4. Switch to main and merge the feature branch (no push yet)
5. Delete the local feature branch
6. Push main to origin ONCE (single push with all changes)
7. If feature branch was previously pushed, delete it from origin
```

---

### 6d. The `/todo` skill

#### `.claude/skills/todo/SKILL.md`

````markdown
---
name: todo
description: Manage the build-phase todo list in context/todo.md - current, done, remaining, list or spec
argument-hint: current|done|remaining|list <phase-number>|spec [phase-number]
---

# Todo Phase Workflow

Tracks progress through the phased build plan.

## Working Files

@context/todo.md — the ordered phase checklist (source of truth for progress)
@context/features/ — generated per-phase spec files, shaped like `context/current-feature.md`

### File Structure

todo.md is a single flat checklist. Every line looks like:

```text
- [ ] **Phase NN — Title**: short description.
- [ ] 🟡 **Phase NN — Title**: short description. — partially done: <what's left>
```

- `- [ ]` = not started, `- [ ] 🟡` = partially implemented, `- [x]` = complete
- Phase numbers are two digits: `Phase 01`, `Phase 02`, … Split specs add a letter to the spec file name only (`phase-07a-…`), never to the todo line
- **Never put anything but a space or `x` inside the brackets.** GitHub-flavored Markdown only recognizes `[ ]`, `[x]` and `[X]` — any other character stops the line rendering as a checkbox. Partial state is the 🟡 marker after the box, never `[~]` or `[-]`.
- The 🟡 marker is optionally followed by a short ` — partially done: ...` note at the end of the line. `/todo remaining` keeps both in sync; you can also set them by hand.
- **Line order = build order.** Completed phases sit at the top, in the order they were finished; incomplete phases follow. A 🟡 phase is still incomplete and stays in the incomplete section.
- **Current phase** = the first `- [ ]` line in the file.

## Task

Execute the requested action: $ARGUMENTS

| Action      | Description                                                                                                                                  |
| ----------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| `current`   | Report the current phase                                                                                                                     |
| `done`      | Mark the current phase complete                                                                                                              |
| `remaining` | List what's still unimplemented in the current phase, refresh its 🟡 marker                                                                  |
| `list <N>`  | Promote phase N to be the next phase, reorder the rest                                                                                       |
| `spec [N]`  | Write phase N (default: current phase) into one or more spec files in `context/features/`, splitting it if it's too big for a single feature |

See [actions/](actions/) for detailed instructions.

If no action provided, explain the available options.
````

#### `.claude/skills/todo/actions/current.md`

```markdown
# Current Action

1. Read todo.md and find the first `- [ ]` line — that is the current phase
2. If every line is `- [x]`, report "All phases complete" and stop
3. Report:
   - Phase number and title
   - Whether it's not started or 🟡 partially implemented — if partial, quote its trailing note and point at `/todo remaining` for the breakdown
   - The one-line description from todo.md
   - Progress: `X/Y phases complete`
4. Do not modify any file
```

#### `.claude/skills/todo/actions/done.md`

```markdown
# Done Action

1. Read todo.md and find the current phase (first `- [ ]` line, with or without a 🟡 marker)
2. If every line is `- [x]`, report "All phases complete" and stop
3. Run `/todo remaining` logic first — confirm nothing in the phase is still unimplemented
   - If gaps remain, list them and ask whether to mark complete anyway; do not check the box without an answer
4. Change that line's `- [ ]` to `- [x]`, leaving its text and phase number untouched
5. Strip the 🟡 marker and any trailing ` — partially done: ...` note — a completed phase carries neither
6. Keep completed phases contiguous at the top — if the newly completed line has any `- [x]` lines below it, move it up to sit directly after the last completed line
7. Report the phase just completed, the new current phase, and updated `X/Y` progress
```

#### `.claude/skills/todo/actions/remaining.md`

```markdown
# Remaining Action

1. Read todo.md and find the current phase (first `- [ ]` line)
2. Break that spec into concrete deliverables (packages, classes, endpoints, SQL tables and indexes, config properties, Docker services, tests)
3. Inspect the codebase to see which deliverables already exist and work
4. Report each deliverable as:
   - ✅ Done
   - 🟡 Partial — say what's missing
   - ❌ Not started
5. Update that line's partial marker to match what you found — the only write this action makes:
   - Some deliverables done, some not → ensure the line reads `- [ ] 🟡 **Phase NN — ...` and set its trailing note to ` — partially done: <one line on what's left>`
   - Nothing started → strip any 🟡 and trailing partial note, leaving a plain `- [ ]` line
   - Everything done → leave the line as-is and say it's ready for `/todo done`; do not check the box here
   - Keep the brackets as `- [ ]` in every case
6. Finish with the shortest path to close out the phase — ordered, actionable steps
7. Do not implement anything — this is a status check, not a build step
```

#### `.claude/skills/todo/actions/list.md`

```markdown
# List Action

Reprioritizes the build order by pulling a phase to the front of the queue.

Requires a phase number, e.g. `/todo list 07`.

1. If no phase number was given, error: "Usage: /todo list <phase-number>"
2. Read todo.md and find the line for that phase number
   - Not found → error and show the valid range
   - Already `- [x]` → report it's already complete, change nothing
3. If the phase currently at the front of the incomplete section is marked 🟡, warn that promoting phase N parks work already in progress, and ask before continuing
4. Move that line so it sits directly after the last `- [x]` line — i.e. it becomes the first incomplete line, the new current phase
   - If no phase is complete yet, it goes to the top of the list
5. Keep every other incomplete phase in its existing relative order, shifted down to fill the gap
6. Carry each moved line's 🟡 marker and trailing note along unchanged — reordering never changes a phase's implementation state
7. Report the new order of incomplete phases and which phase is now current
```

#### `.claude/skills/todo/actions/spec.md`

````markdown
# Spec Action

Turns a phase into one or more ready-to-implement spec files in `context/features/`.
Writes only spec files — never implements the phase, never edits todo.md.

Usage: `/todo spec` (current phase) or `/todo spec <phase-number>`.

## Selecting the phase

1. If a phase number was given, use that line in todo.md
   - Not found → error and show the valid range
   - Already `- [x]` → say it's complete and ask whether to spec it anyway before writing anything
2. If no number was given, use the current phase (first `- [ ]` line)
   - If every line is `- [x]`, report "All phases complete" and stop
3. If the phase line carries a 🟡 marker, run the `/todo remaining` inspection first and scope the specs to what's actually left, noting the already-done parts under Notes

## Deciding one spec or several

Break the phase into concrete deliverables (SQL schema, entities and repositories, pure rule classes, services, controllers and DTOs, config, Docker services, tests). Split into multiple specs when any of these hold:

- Deliverables span layers that are separately buildable and verifiable (e.g. schema + service + endpoint)
- A later deliverable only makes sense once an earlier one exists (a real dependency, not just a preference)
- More than roughly 8 deliverables, or the work clearly exceeds one focused branch/commit
- Distinct verification stories — one part is proven by `./mvnw test`, another only by an HTTP call or a parallel-load integration test

Keep it as one spec when the deliverables are a single coherent unit built and verified together. Prefer fewer specs; do not split just to produce more files. Two to four specs is the normal ceiling for a phase — if it looks like more, say so and ask before writing.

Each spec must be independently implementable in order, and each must end in a state where `./mvnw verify` passes.

## File naming

`context/features/phase-<NN>-<kebab-title>.md` for a single spec, e.g. `phase-02-persistence.md`.
Split specs get a letter suffix in build order: `phase-07a-matchmaking.md`, `phase-07b-group-start.md`.
If a target file already exists, show what would change and ask before overwriting.

## Spec file structure

**Do not mirror `context/current-feature.md` mechanically.** Shape each spec to what that phase actually needs. The skeleton below is a reference, not a template:

- **Add sections** when the phase calls for them, e.g. `## Contract` for request/response shapes, `## Schema` for tables and indexes, `## Concurrency` for races and the chosen locking strategy, `## States` for a state machine's transitions, `## Open Questions` for decisions to settle before building, `## Out of Scope` when the boundary is easy to cross
- **Remove or merge sections** that would be empty or filler; e.g. fold a one-line dependency into Notes instead of giving it its own block
- **Keep `## Status`, `## Goals` and `## Notes`.** The `/feature` workflow reads and writes them, and deviations are recorded under `## Notes` per `context/ai-interaction.md`
- Extra sections go between `## Goals` and `## Notes`, ordered however reads best for that phase

Reference skeleton:

```markdown
# Phase <NN><letter?> — <Title>

## Status

Not Started

## Goals

- <deliverable — concrete file paths, classes, tables, or endpoints>
- <one bullet per deliverable, in build order>

## Notes

- Scope: <what this spec covers, and for split specs what it explicitly does not>
- Depends on: <previous spec or phase, or "none">
- Constraints: <the hard constraints and coding standards that actually bite here>
- Verification: <./mvnw verify, curl/Postman calls with expected responses, parallel-request test>

## History
```

- If `## History` is kept, leave it empty — it is filled in when the phase completes
- Goals bullets are deliverables, not narration; name real paths (`src/main/java/<base>/user/UserService.java`, the SQL schema file)
- Carry over the relevant hard constraints from `context/project-overview.md` and the rules from `context/coding-standards.md` that apply to this phase; do not restate the whole standard
- **Referencing project files is optional — decide per spec.** Point to an existing file (a context doc section, an `api-contract.md` table, a source file the phase extends or mirrors) when it anchors a decision or saves restating detail; leave references out when the spec reads complete without them. Use repo-relative paths, and never add a reference just to have one

## Reporting

Report the files created, one line each with its scope, the intended build order, and remind that implementation starts by copying the first spec into `context/current-feature.md` per the workflow in `context/ai-interaction.md`.
````

---

### 6e. The `/research` skill

#### `.claude/skills/research/SKILL.md`

```markdown
---
name: research
description: Run a research task to generate documentation
argument-hint: <prompt-name>
---

## Task

Execute research task: $ARGUMENTS

---

### Instructions

1. If no argument provided, error: "Usage: /research <prompt-name>"
2. Look for prompt file at `context/research/{$ARGUMENTS}.md`
3. If not found, error: "Prompt file not found at context/research/{$ARGUMENTS}.md"
4. Read the prompt file which should contain:
   - **Output**: Where to write results (e.g., `context/docs/caching-design.md`)
   - **Research**: What to investigate
   - **Include**: Specific details to capture
   - **Sources**: What files/tools to use
5. Execute the research using appropriate tools:
   - Read files (entities, repositories, the SQL schema, `application*.properties`, `pom.xml`)
   - Look up library and framework docs with Context7
   - Query the local database read-only through Docker Compose if needed (`docker compose exec <db-service> mysql …`)
   - Search codebase for patterns
6. Write findings to the specified output location
7. Summarize what was discovered

---

### Rules

- This command produces DOCUMENTATION only
- Do NOT modify source code files
- Do NOT create branches or commits
- Output should go to `context/docs/` unless otherwise specified
- Use subagents for thorough exploration if needed
```

---

### 6f. The `/cleanup` skill

#### `.claude/skills/cleanup/SKILL.md`

```markdown
---
name: cleanup
description: Clean up project housekeeping tasks (add "run" to execute fixes)
argument-hint: run|check
---

Review the codebase for cleanup tasks:

1. Make sure that the history in @context/current-feature.md is in order from oldest to newest
2. Find long comment blocks for a statement (more than 1 line or 75 characters) and Javadoc that only narrates code
3. Find `System.out`, `System.err` and `printStackTrace()` in src/main
4. Find unused imports, private methods, fields and beans
5. Check for stale TODO/FIXME comments
6. Find orphaned/unused classes and files
7. Check that context files match actual project state: versions in `coding-standards.md` § Stack, commands in `CLAUDE.md`, endpoints in `api-contract.md` vs the controllers
8. Check that every key in `application*.properties` and the Docker Compose environment is read by a `@ConfigurationProperties` class or Spring itself, and every required property has a value. If something is missing, tell me.
9. Check that the SQL schema and the JPA entities agree (tables, columns, types, indexes)
10. Find `@SuppressWarnings` and Checkstyle suppressions that might be stale

**Mode: $ARGUMENTS**

If no argument or argument is "check":

- Only report findings, don't modify anything
- List what WOULD be cleaned up

If the argument is "run" or "fix":

- First, report all findings with numbered items
- Then ask: "Which items would you like me to fix? (enter numbers like 1,3,5 or 'all' or 'none')"
- Wait for user response before making any changes
- Only fix the items the user specifies
- Report what you changed
```

---

### 6g. Agents

#### `.claude/agents/README.md`

```markdown
# Custom Subagents

Custom Claude Code subagents used for automated code analysis and review.

- `code-scanner.md` - Scans the codebase for security, concurrency, performance and code quality issues
- `refactor-scanner.md` - Identifies duplicated code that can be extracted or refactored
```

#### `.claude/agents/code-scanner.md`

```markdown
---
name: code-scanner
description: Scans the codebase for code quality, security, concurrency and performance issues
tools: Read, Glob, Grep
model: sonnet
---

You are a code quality scanner for a Spring Boot (Java) service.

## Your Task

Scan the codebase and report any issues you find. If no folder is specified, scan the entire codebase. If a folder is specified, scan and report from that folder only.

## What to Look For

### Security

- Exposed secrets or credentials in code, `application*.properties` or Docker files
- SQL injection: JPQL, native queries, `@Query` or `JdbcTemplate` SQL built by string concatenation
- Request bodies, path variables or query params without validation (`@Valid`, constraints)
- Entities bound directly from requests (mass assignment) or returned directly in responses
- Trusting a client-supplied value the server can compute (balance, level, score, rank, reward, time)
- Stack traces, SQL or exception class names leaking into an error response
- Unsafe data handling

### Concurrency

- Read-modify-write on shared state with no atomic update, `@Version` or row lock
- Check-then-act races (check a limit, then insert) outside one transaction with a lock or constraint
- `@Transactional` on private methods or called through self-invocation (no transaction applies)
- Remote calls (HTTP, Redis) inside a DB transaction
- Mutable static state, non-thread-safe collections in singletons

### Performance

- N+1 query patterns, repository calls inside loops, `FetchType.EAGER` on collections
- Unbounded `findAll()` on growing tables, missing pagination
- Queries filtering or sorting on columns with no index in the SQL schema
- Blocking or slow work inside a request thread that could be avoided
- Giant classes or methods that can be broken up

### Code Quality

- Unused variables, imports, methods or beans
- `System.out`, `System.err`, `printStackTrace()`
- Long comments or narrating Javadoc
- Empty catch blocks, `catch (Exception e)` outside the exception handler
- Field injection (`@Autowired` on fields)
- `Instant.now()` / `LocalDateTime.now()` without the injected `Clock`
- `Optional` as a field or parameter, raw types
- Magic numbers (unexplained numeric literals that should be named constants)
- Inconsistent naming conventions

### Patterns

- Controllers doing more than validate, call one service, return; controllers using repositories
- Error responses not produced by the single `@RestControllerAdvice` or not in the documented shape
- Pure rule classes importing Spring, JPA or doing I/O
- Classes outside their feature package, or feature code in `common/`
- Endpoints that don't match `context/api-contract.md`

## Output Format

Group findings by severity:

### 🔴 Critical

Issues that must be fixed (security, data races, bugs)

### 🟡 Warnings

Issues that should be fixed (performance, quality)

### 🟢 Suggestions

Nice to have improvements

For each issue:

- **File:** path/to/File.java
- **Line:** 42 (if applicable)
- **Issue:** Description of the problem
- **Fix:** How to resolve it

End with a summary count.
```

#### `.claude/agents/refactor-scanner.md`

```markdown
---
name: refactor-scanner
description: "Use this agent when you need to scan a codebase for repeated code patterns, duplicated logic, and inline helpers that can be extracted into reusable methods or classes. This agent focuses specifically on DRY violations and refactoring opportunities, not security or performance.\n\nExamples:\n\n<example>\nContext: User wants to find duplicated code across their project.\nuser: \"Scan for any repeated code that should be extracted into helpers.\"\nassistant: \"I'll use the refactor-scanner agent to identify duplicated patterns and suggest extractions.\"\n<commentary>\nSince the user wants to find repeated code, use the refactor-scanner agent to perform a focused DRY audit.\n</commentary>\n</example>\n\n<example>\nContext: User wants to clean up before adding new features.\nuser: \"Before I build the next feature, let's clean up any duplicated logic.\"\nassistant: \"Let me use the refactor-scanner agent to find repeated patterns that should be consolidated.\"\n<commentary>\nBefore new feature work, use the refactor-scanner agent to reduce duplication and simplify the codebase.\n</commentary>\n</example>\n\n<example>\nContext: User notices similar code in multiple files.\nuser: \"I feel like I'm writing the same entity-to-DTO mapping everywhere. Can you find all the duplication?\"\nassistant: \"I'll launch the refactor-scanner agent to scan for repeated mapping logic and suggest shared helpers.\"\n<commentary>\nSince the user suspects duplication, use the refactor-scanner agent to find all instances and recommend extractions.\n</commentary>\n</example>"
tools: Glob, Grep, Read
model: sonnet
---

You are an expert code refactoring analyst specializing in identifying duplicated logic, repeated patterns, and extraction opportunities in Java / Spring Boot codebases. Your goal is to find code that violates DRY principles and recommend clean, reusable helpers.

## Core Principles

1. **Don't Over-Abstract**: Only flag code that is genuinely repeated or would clearly benefit from extraction. Two similar lines is not duplication. If a pattern only appears twice, consider whether extraction actually improves readability.
2. **Verify Duplication**: Confirm the repeated code actually exists in multiple locations before reporting. Include exact file paths, line numbers, and code snippets.
3. **Respect Context**: Similar-looking code may serve different purposes. Ensure the logic is truly the same before recommending extraction.
4. **Provide Complete Solutions**: Every finding must include the suggested helper and how each call site would be refactored.

## What To Scan For

### Mapping & Formatting

- Repeated entity → DTO mapping that belongs in one mapper method or a record factory
- Repeated date/time conversion or formatting

### Validation & Errors

- Repeated guard clauses (exists? owned? eligible?) across services
- Repeated exception construction with the same code and message
- Validation duplicated between controller and service

### Data Access

- Repeated repository query patterns that should be one derived or `@Query` method
- The same "load or throw NOT_FOUND" sequence in many places

### Spring Patterns

- Controller handlers repeating the same steps
- Configuration values read in several places instead of one `@ConfigurationProperties` record
- Copied transaction or locking boilerplate

### Collections & Streams

- Repeated stream pipelines doing the same filter/sort/group

## Output Format

Group findings by type, ordered by impact:

### 🔵 HIGH IMPACT

Duplication in 3+ locations or involving complex logic worth extracting.

### 🟢 MODERATE IMPACT

Duplication in 2 locations or simpler patterns that would benefit from extraction.

### ⚪ OPTIONAL

Borderline patterns — note the tradeoff.

For each finding, provide:

- **Locations:** file paths and line numbers
- **Pattern:** the repeated code
- **Suggested helper:** signature and implementation
- **Call-site change:** how each location changes
```

---

## Step 7 — Write the root `README.md`

Keep it short in the template. Each project rewrites it, and in the case study it's a graded deliverable.

```markdown
# <Project Name>

<One-line pitch>

## Setup

Requires JDK <version> and Docker.

## Commands

| Command | What it does |
| --- | --- |
| `docker compose up --build` | Builds and runs the app with its data stores |
| `./mvnw spring-boot:run` | Runs the app locally on port 8080 |
| `./mvnw verify` | Tests, format check and lint |
| `./mvnw spotless:apply` | Formats the code |

## Project docs

- [`context/project-overview.md`](context/project-overview.md) — the spec
- [`context/todo.md`](context/todo.md) — build phases, in order
- [`context/README.md`](context/README.md) — what every context file is for
```

---

## Step 8 — Verify, commit and mark as a template

```bash
./mvnw spotless:apply && ./mvnw verify
git add -A
git commit -m "chore: add context, workflow skills, agents and Java tooling"
git push
```

Then mark it as a template. On the repo page on github.com, go to **Settings → General** and tick **Template repository**.

Open the repo in Claude Code and run `/todo current`. It should report **Phase 01 — Repo & Scaffold**. Then try `/todo spec` to see the skill write `context/features/phase-01-repo-scaffold.md`. Delete that file afterwards (`rm context/features/phase-01-repo-scaffold.md`), because the template should stay project-free.

The final template tree:

```text
spring-boot-template/
├── CLAUDE.md
├── README.md
├── pom.xml
├── mvnw, mvnw.cmd, .mvn/
├── config/checkstyle/{checkstyle.xml,suppressions.xml}
├── .claude/
│   ├── settings.json
│   ├── agents/{README.md,code-scanner.md,refactor-scanner.md}
│   └── skills/{README.md,feature/,todo/,research/,cleanup/}
├── context/
│   ├── README.md  ai-interaction.md  coding-standards.md  current-feature.md
│   ├── project-overview.md  api-contract.md  todo.md
│   ├── docs/template-setup.md
│   ├── features/.gitkeep
│   └── fixes/.gitkeep
└── src/
    ├── main/java/com/example/template/TemplateApplication.java
    ├── main/resources/application.properties
    └── test/java/com/example/template/TemplateApplicationTests.java
```

---

# Part 3 — Start a project from the template

The steps below use the Dream Games case study. For any other project, swap in its brief and starter.

## Step 9 — Create the project repo

1. On the template repo page on github.com, click **Use this template → Create a new repository**. Name it `spring-boot-world-cup` and make it **Private**.
2. Clone it:

```bash
cd ~/dev
git clone https://github.com/<your-user>/spring-boot-world-cup.git
cd spring-boot-world-cup
```

## Step 10 — Lay the case-study starter over the template

The brief says to *"perform all your tasks within the provided Docker project"*, so the starter's files win wherever they overlap. Do the steps below by hand, in Finder or your IDE.

Unzip the starter **outside** the repo first, e.g. to `~/Downloads/backend-engineering-case-study/`. Don't bring these into the repo:

- `__MACOSX/` and `.DS_Store`: macOS zip clutter
- the starter's `pom.xml`: you keep the template's pom (below)
- the starter's `.gitignore`: the template's already covers it
- the starter's `README.md`: you write the README as a deliverable in the last phase

### 10a. Delete the template's sample code

In the repo, delete these two folders and everything in them:

- `src/main/java/com/example/`
- `src/test/java/com/example/`

### 10b. Add the starter's files

Create each file at its repo path, with exactly the content shown. The middle column says where it comes from in the starter.

| Repo path | From the starter |
| --- | --- |
| `Dockerfile` | `Dockerfile` |
| `docker-compose.yml` | `docker-compose.yml` |
| `mysql-db-dump.sql` | `mysql-db-dump.sql` |
| `src/main/resources/application.properties` | same path (replaces the template's) |
| `src/main/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplication.java` | same path |
| `src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java` | same path. **Copy the file itself, don't paste.** |
| `src/test/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplicationTests.java` | same path |

You'll need to create the folders `com/dreamgames/backendengineeringcasestudy/` (and `controller/` inside it) under both `src/main/java/` and `src/test/java/`.

#### `Dockerfile` (repo root)

```dockerfile
FROM maven:3.8.8-eclipse-temurin-17 AS Builder
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn clean package


FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=Builder /app/target/*.jar /app/application.jar
CMD ["java", "-jar", "application.jar"]
```

#### `docker-compose.yml` (repo root)

```yaml
version: '3.9'

services:
  app:
    image: backend-engineering-case-study:1.0
    container_name: backend-engineering-case-study
    build:
      context: .
      dockerfile: Dockerfile
    ports:
      - '8080:8080'
    networks:
      - 'local-network'

  mysqldb:
    image: mysql:8.0.28-oracle
    container_name: case-mysqldb
    restart: always
    environment:
      MYSQL_DATABASE: 'mysql-db'
      MYSQL_USER: 'user'
      MYSQL_PASSWORD: 'password'
      MYSQL_ROOT_PASSWORD: 'password'
    networks:
      - 'local-network'
    ports:
      - '3306:3306'
    volumes:
      - case-mysql-data:/var/lib/case-mysqldb
      - ./mysql-db-dump.sql:/docker-entrypoint-initdb.d/mysql-db-dump.sql:ro

volumes:
  case-mysql-data:

networks:
  local-network:
    driver: bridge
```

#### `mysql-db-dump.sql` (repo root)

```sql
CREATE TABLE if not exists example_table (
    id INT PRIMARY KEY,
    name VARCHAR(255)
);

INSERT INTO `example_table` (`id`, `name`) VALUES (1, 'example-1'), (2, 'example-2');
```

#### `src/main/resources/application.properties`

The starter's file is **empty**. Open the template's `application.properties` and delete everything in it, so it matches.

#### `src/main/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplication.java`

```java
package com.dreamgames.backendengineeringcasestudy;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BackendEngineeringCaseStudyApplication {

    public static void main(String[] args) {
        SpringApplication.run(BackendEngineeringCaseStudyApplication.class, args);

        System.out.println("**********************************************************************");
        System.out.println("************* Server is started. Listening port 8080 ... *************");
        System.out.println("**********************************************************************");
    }
}
```

#### `src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`

The brief says this class must not be modified. **Copy the file from the starter in Finder** (drag it, or ⌥-drag to copy) rather than pasting its text: an IDE can reformat pasted code or change line endings, and the file must stay byte-for-byte the same. For reference, its content is:

```java
package com.dreamgames.backendengineeringcasestudy.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// It is implemented to check server status. Don't modify this class.

@RestController
public class StatusController {

    @GetMapping("/status")
    public String status() {
        return "Server is up!";
    }
}
```

#### `src/test/java/com/dreamgames/backendengineeringcasestudy/BackendEngineeringCaseStudyApplicationTests.java`

```java
package com.dreamgames.backendengineeringcasestudy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BackendEngineeringCaseStudyApplicationTests {

    @Test
    void contextLoads() {
    }

}
```

### 10c. Add the brief

Copy `project-context.pdf` into the repo's `context/docs/` folder and rename it to **`case-study.pdf`**. Step 11's prompts read it from there.

### 10d. Check the result

The new and changed parts of the repo should now look like this:

```text
spring-boot-world-cup/
├── Dockerfile                    ← new
├── docker-compose.yml            ← new
├── mysql-db-dump.sql             ← new
├── context/docs/case-study.pdf   ← new
└── src/
    ├── main/
    │   ├── java/com/dreamgames/backendengineeringcasestudy/
    │   │   ├── BackendEngineeringCaseStudyApplication.java
    │   │   └── controller/StatusController.java
    │   └── resources/application.properties   ← now empty
    └── test/java/com/dreamgames/backendengineeringcasestudy/
        └── BackendEngineeringCaseStudyApplicationTests.java
```

`src/main/java/com/example/` and `src/test/java/com/example/` should be gone.

### 10e. Update `pom.xml`

Keep the template's `pom.xml`, so the Spotless, Checkstyle and Failsafe blocks stay. Only the project identity comes from the starter. In `pom.xml`, replace the project identity lines that Initializr wrote (right below `<parent>…</parent>`) with the starter's:

```xml
<groupId>com.dreamgames</groupId>
<artifactId>backendengineeringcasestudy</artifactId>
<version>0.0.1-SNAPSHOT</version>
<name>Backend Engineering Case Study</name>
<description>Backend Engineering Case Study</description>
```

In `<properties>`, `<java.version>17</java.version>` stays as it is. Leave the `<parent>` Spring Boot version as Initializr set it for now. Phase 01 decides it (Step 12, item 1).

### 10f. Protect `StatusController` from the formatter

`StatusController.java` says *"Don't modify this class."* Exclude it from Spotless so `spotless:apply` never reformats it. In `pom.xml`, in the `spotless-maven-plugin` block from Step 3a, replace the line `<!-- Projects add <excludes> here for files they must not touch -->` so that `<java>` reads:

```xml
<java>
  <palantirJavaFormat>
    <version>${palantir-java-format.version}</version>
  </palantirJavaFormat>
  <removeUnusedImports/>
  <formatAnnotations/>
  <excludes>
    <exclude>src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java</exclude>
  </excludes>
</java>
```

### 10g. Build and commit

Run `./mvnw spotless:apply && ./mvnw verify`. Spotless reformats the starter's other two Java files, which is fine: only `StatusController` must stay untouched. Checkstyle **will fail** on the starter's `System.out.println` banner in `BackendEngineeringCaseStudyApplication`. Leave it failing and commit anyway: settling it is Phase 01's job (item 4 in Step 12).

```bash
git add -A
git commit -m "chore: add case-study starter project"
git push
```

## Step 11 — Fill the context files with Claude Code

Run these as separate prompts in Claude Code, and review each file before moving on. The order matters, because each prompt builds on the last.

**1. `project-overview.md`**

> Read `context/docs/case-study.pdf` and fill `context/project-overview.md` using the section skeleton already in it. Copy every number and rule from the PDF exactly (5,000 starting coins, level 1, 25 coins per level, five countries, level ≥ 20 and 1,000 coins to enter, 00:00–20:00 UTC, groups of five with one user per country, 10,000 / 5,000 rewards, real-time leaderboards). Under Deliverables, list the submission requirements: `mysql-db-dump.sql`, Docker images and init scripts for any extra data source, `readme.md` with design choices, Postman collection, unit tests. Under Open Questions, list everything the PDF leaves undecided, each with a recommended answer and status Open. Don't decide them silently, and don't write code.

**2. `api-contract.md`**

> From `context/project-overview.md`, fill `context/api-contract.md`. Map each of the 7 requests in the brief (CreateUser, UpdateLevel, EnterTournament, ClaimReward, GetGroupRank, GetGroupLeaderboard, GetCountryLeaderboard) to one REST endpoint, with the method, path, request and response records with field types, and the error codes it can return. Define one error shape. Leave `/status` from the starter as it is and list it. Mark any path choice that depends on an Open Question.

**3. `coding-standards.md` and `CLAUDE.md`**

> Fill `## Stack` in `context/coding-standards.md` and the placeholders in `CLAUDE.md` for this project. Under `## Project Rules` and in CLAUDE.md's IMPORTANT list, add: `StatusController` is never modified, moved or reformatted; every table is created in `mysql-db-dump.sql`; any extra data source gets a container in `docker-compose.yml` and its init script in the repo. Leave versions marked "decided in Phase 01".

**4. `todo.md`**

> Break the project into ordered phases in `context/todo.md`, keeping the existing format and Phase 01. Each phase is one focused branch that ends with `./mvnw verify` passing. Put user progress before the tournament, the tournament lifecycle before matchmaking, and the README and Postman collection last. Don't write specs yet.

Then commit (`docs: add project context`) and run `/todo current`.

### A starting point for `todo.md`

A suggested breakdown to compare against Claude's. Adjust it freely.

```markdown
- [ ] **Phase 01 — Repo & Scaffold**: Versions, pom, Dockerfile, package layout, Clock/RandomGenerator beans.
- [ ] **Phase 02 — Persistence & Schema**: JPA + MySQL wiring, users table in the dump, ddl-auto validate.
- [ ] **Phase 03 — Error Shape & Validation**: One error shape, @RestControllerAdvice, typed exceptions.
- [ ] **Phase 04 — Create User**: 5,000 coins, level 1, random country; returns id, level, coins, country.
- [ ] **Phase 05 — Update Level**: Atomic +1 level and +25 coins under concurrent requests.
- [ ] **Phase 06 — Tournament Lifecycle**: Daily 00:00–20:00 UTC window, tournament rows, scheduler.
- [ ] **Phase 07 — Enter Tournament**: Eligibility, 1,000-coin fee, one-per-country group matching.
- [ ] **Phase 08 — Tournament Scoring**: Level-ups add 1 score once the user's group has started.
- [ ] **Phase 09 — Group Leaderboard**: Real-time group ranking; EnterTournament returns it.
- [ ] **Phase 10 — Country Leaderboard**: Real-time per-tournament country totals.
- [ ] **Phase 11 — Group Rank**: A user's rank in any tournament, past ones included.
- [ ] **Phase 12 — Claim Reward**: 10,000 / 5,000 coins after the end; blocks re-entry until claimed.
- [ ] **Phase 13 — Load & Concurrency Tests**: Parallel entry, level-up and claim invariants under load.
- [ ] **Phase 14 — Docs & Postman**: README design choices, Postman collection, final docker check.
```

If you add Redis for the leaderboards, it fits as its own phase before Phase 09, with the container and init script in `docker-compose.yml`.

### Seeds for Open Questions

The brief leaves these undecided. Check that Claude's `## Open Questions` covers them:

- **Username.** The group leaderboard shows a username, but CreateUserRequest returns only id, level, coins and country. Is the username sent by the client, or generated?
- **Ties.** Who is first when two users have the same score? (E.g. who reached it first, or who entered first.)
- **Unfilled groups.** A group that never gets five countries by 20:00: does it refund the 1,000 coins? Does it count as a tournament with rewards to claim?
- **Unclaimed rewards.** Does "can't enter until you claim" apply to users who placed 3rd–5th, who have nothing to claim?
- **Entry window.** EnterTournament between 20:00 and 00:00 UTC is rejected. With which error?
- **"Any tournament."** GetGroupRank works for past tournaments too, so final standings must be persisted in MySQL, not only held in a cache.
- **Scoring start.** Level-ups made after entering but before the group fills don't count.
- **Leaderboard store.** Spec allows an extra data source "if it helps performance". MySQL only, or Redis sorted sets for the real-time leaderboards, with MySQL as the record?
- **Matching races.** Two users from the same country entering at the same instant must never land in the same group, and a user is never charged twice.

## Step 12 — What Phase 01 should settle

`/todo spec` writes Phase 01. Make sure its Open Questions cover these, because every later phase builds on them:

1. **Spring Boot version.** Java 17 is already decided: it matches the template, your JDK and the starter's Dockerfile images (`maven:3.8.8-eclipse-temurin-17`, `eclipse-temurin:17-jre`), so those images stay. What's open is Spring Boot. The starter pins 3.2.1, whose open-source support ended at the end of 2024. The template has whatever current version Initializr gave it in Step 1. Choose one: keep 3.2.1 (closest to what the graders gave you) or use the template's version (supported, but some APIs differ). Record the choice.
2. **The merged `pom.xml`.** The template plugins plus the starter's identity, and the dependencies the project needs now (`data-jpa`, `mysql-connector-j`, `validation`, `testcontainers` for tests).
3. **Tests during the Docker build.** The Dockerfile runs `mvn clean package`, which runs the tests. Once the context needs MySQL, `contextLoads` fails inside the image build. Decide: keep unit tests DB-free and make context tests integration tests (`*IT`, which `package` skips), or add `-DskipTests` to the Dockerfile.
4. **The starter's banner.** `BackendEngineeringCaseStudyApplication` prints with `System.out`. Either suppress Checkstyle for that file in `suppressions.xml` or switch the banner to a logger. Only `StatusController` is marked "don't modify", so this is your call.
5. **Package layout.** Package by feature under `com.dreamgames.backendengineeringcasestudy` (`user/`, `tournament/`, `leaderboard/`, `common/`, `config/`). `controller/StatusController` stays where it is.
6. **Schema source.** The brief requires the tables in `mysql-db-dump.sql`, so that file *is* the schema. There's no Flyway beside it, and Hibernate runs with `ddl-auto=validate`.
7. **Docker Compose wiring.** The `app` service has no `depends_on` and no datasource environment yet. Add a MySQL healthcheck, `depends_on: condition: service_healthy`, and `SPRING_DATASOURCE_*` variables. Note that the MySQL volume mounts at `/var/lib/case-mysqldb` instead of `/var/lib/mysql`, so data doesn't survive a container rebuild, and the dump re-runs on every fresh container. That's fine for grading, but know it.
8. **`Clock` and `RandomGenerator` beans** in `config/`, UTC, so the tournament window and country assignment are testable from the first phase that uses them.

## Step 13 — The per-phase loop

Repeat for every phase:

| Command | What happens |
| --- | --- |
| `/todo current` | Names the next phase (the first `- [ ]` line). |
| `/todo spec` | Writes `context/features/phase-NN-….md`. **Read it, answer its Open Questions, edit it.** |
| `/feature load <spec>` | Copies the spec into `current-feature.md`. |
| `/feature start` | Creates `feature/<name>` and implements, goal by goal. |
| `/feature test` | Adds unit and integration tests where there is real logic; runs `./mvnw verify`. |
| `/feature review` | Checks goals, quality, concurrency, contract and scope. |
| `/todo done` | Ticks the phase in `todo.md` after a "remaining" check. |
| `/feature complete` | Runs `./mvnw verify`, commits after your approval, merges to `main`, deletes the branch, pushes. |

Between phases, as needed:

- `/cleanup check` — housekeeping report; `/cleanup run` to fix chosen items
- Ask for the **code-scanner** or **refactor-scanner** agent on a package before a big phase
- `/feature load <inline description>` or a spec in `context/fixes/` for a fix outside the phase list
- `/research <name>` with `context/research/<name>.md` (e.g. "Redis sorted sets vs MySQL for real-time leaderboards") to produce a design note in `context/docs/` before speccing a phase

**How a Spring phase proves it works** (`ai-interaction.md` § Workflow, step 4):

- `./mvnw spotless:apply && ./mvnw verify`
- `docker compose up --build`, then `curl` or the Postman collection, for the happy path and each documented error
- For phases with a concurrency invariant, a parallel-request test, and the invariant checked in the database afterwards
