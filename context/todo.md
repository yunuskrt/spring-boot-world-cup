# World Cup — Build Phases

Line order is build order; the current phase is the first `- [ ]` line.

Workflow per phase: `/todo current` → `/todo spec` → `/feature load <spec>` → `/feature start` → `/feature test` → `/feature review` → `/todo done` → `/feature complete`.

This todo file is for developer-side use.

## Phases

- [x] **Phase 01 — Repo & Scaffold**: Settle versions, tooling, package layout and project files.
- [x] **Phase 02 — Persistence & Schema**: JPA + MySQL wiring, users table in the dump, Compose healthcheck, Testcontainers.
- [x] **Phase 03 — Error Shape & Validation**: One error shape, @RestControllerAdvice, typed exceptions, base codes.
- [x] **Phase 04 — Create User**: 5,000 coins, level 1, random country, username; returns progress.
- [x] **Phase 05 — Update Level**: Atomic +1 level and +25 coins under concurrent requests.
- [x] **Phase 06 — Tournament Lifecycle**: Daily 00:00–20:00 UTC window from the Clock, tournament rows.
- [ ] 🟡 **Phase 07 — Enter Tournament & Matchmaking**: Level ≥ 20, 1,000-coin fee, one-per-country groups. — partially done: 07b entry endpoint, eligibility, fee, ALREADY_ENTERED
- [ ] **Phase 08 — Tournament Scoring**: Level-ups add 1 score once the group has begun, until 20:00 UTC.
- [ ] **Phase 09 — Group Leaderboard**: Real-time group ranking with the tie rule; EnterTournament returns it.
- [ ] **Phase 10 — Country Leaderboard**: Real-time per-tournament totals for all five countries.
- [ ] **Phase 11 — Group Rank**: A user's rank in any tournament, past ones served from MySQL.
- [ ] **Phase 12 — Tournament Settlement**: Freeze final scores and ranks at 20:00; unfilled-group handling.
- [ ] **Phase 13 — Claim Reward**: 10,000 / 5,000 coins once, after the end; blocks re-entry until claimed.
- [ ] **Phase 14 — Load & Concurrency Tests**: Parallel level-up, entry, matching and claim invariants.
- [ ] **Phase 15 — Docs & Postman**: readme.md design choices, Postman collection, final Docker check.

---

## Deferred

Not phases yet — promoted into the list above only when scoped.

- **Redis leaderboards** (Open Question 9): its own phase before Phase 09, with its container and init script.
- **Idempotent level-ups** (Open Question 18): an idempotency key on UpdateLevel for client retries.
- **Authentication** (Open Question 17): tokens instead of a bare user id in the path.
