# Restructure Plan (before Phase 15)

Tidy the codebase with `/cleanup`, `code-scanner` and `refactor-scanner` without changing how the app behaves. Follow the steps in order.

## Rules

- The tools only **report**. Nothing changes until you pick items to apply.
- **Apply:** stale comments, dead code, doc drift, real defects, and extractions of code repeated 3+ times.
- **Don't apply here:** anything that changes behaviour (an error code, a check, a lock, an isolation level). It gets its own `fix/` branch and spec.
- **Never touch:** `StatusController`, the SQL inside `@Query`, where `@Transactional` sits, the order of lock calls, existing test assertions.
- **Scope:** `src/main/java`, `mysql-db-dump.sql`, `application.properties`. Tests are the safety net, not the target.

## Step 0 — Branch and baseline

```bash
git checkout main && git pull
git checkout -b chore/pre-phase-15-cleanup
./mvnw spotless:apply && ./mvnw verify
```

Write down the counts: **226** unit tests, **112** integration tests, `BUILD SUCCESS`.

## Step 1 — Housekeeping

In Claude Code:

```text
/cleanup run
```

It lists numbered findings, then asks which to fix. Answer with the safe ones, e.g. `1, 3, 4`, or `none`.

## Step 2 — Scan

One prompt, both scanners in parallel:

```text
Run the code-scanner subagent on src/main/java, mysql-db-dump.sql and
src/main/resources/application.properties, and the refactor-scanner subagent
on src/main/java, in parallel. Report only. Then sort every finding against
the specs in context/features into: safe fix / changes behaviour / by design.
```

## Step 3 — Apply

```text
apply 2, 5, 7
```

Pick only the **safe fix** items. Apply the code-scanner fixes before the refactor-scanner ones. Leave the others, or note them for a `fix/` branch.

## Step 4 — Prove nothing changed

```bash
./mvnw spotless:apply && ./mvnw verify
git diff --stat main -- src/main
git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java
```

| Check | Pass when |
| --- | --- |
| `verify` | `BUILD SUCCESS`, test counts equal or higher than Step 0 |
| `git diff --stat` | Only the files you chose to change |
| `StatusController` diff | No output |
| By eye | Every change in `src/main` is a rename, a deletion or a move into a helper |

`TournamentDayLoadIT` (invariants under load) and `QueryPlanIT` (index use) run inside `verify`.

If a level-up, entry or matchmaking class changed, also run this and compare with the 50-client rows in `context/features/phase-14b-load-measurement.md`:

```bash
./mvnw verify -Pload -Dload.clients=50
```

## Step 5 — Commit and merge

```text
yes, commit, merge and push
```

One `refactor:` commit on the branch, a fast-forward merge into `main`, the branch deleted, one push.

Then start Phase 15 with `/todo spec`.
