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

- Phase 01 — Repo & Scaffold: Boot 4.2.0, Clock/Random beans, verify green
- Phase 02 — Persistence & Schema: users table, validate, Testcontainers
- Phase 03 — Error Shape & Validation: one error body, advice, base codes
- Phase 04 — Create User: POST /users, random country, unique username
- Phase 05 — Update Level: atomic +1 level/+25 coins, parallel-safe
- Phase 06 — Tournament Lifecycle: daily UTC window, race-safe day rows
- Phase 07a — Groups & Matchmaking: country lock rows, race-safe joins
- Phase 07b — Enter Tournament: user lock, fee once, 201 group leaderboard
- Phase 08 — Tournament Scoring: atomic +1 score once started, before 20:00
- Phase 09 — Group Leaderboard: real-time GET, ties to first to reach score
- Phase 10 — Country Leaderboard: real-time totals, sharded counters
- Phase 11 — Group Rank: rank in any tournament, computed from the group
- Phase 12a — Final Results: 20:01 grace, 10 s write timeout, no late start
- Phase 12b — Unfilled Group Refunds: fee back on next level-up or entry
- Phase 13a — Claim Reward: 10k/5k once from 20:01, every place claims
- Phase 13b — Claim Before Re-entry: every started-group place claims first
- Phase 14a — Mixed-Load Invariants: a day under load, EXPLAIN on hot paths
- Phase 14b — Load Measurement: opt-in -Pload, 8 matchmaking lanes, pool 30
- Phase 15 — Docs & Postman: README, Newman collection, fresh-clone check
