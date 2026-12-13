# Phase 10 — Country Leaderboard

## Status

Complete

## Goals

Open Questions 1 to 3 below were all decided as recommended, and the Goals follow them.

- **`mysql-db-dump.sql`:** new table `country_scores` (see Schema).
- **`leaderboard/CountryScoreId.java`:** `@Embeddable` record `(long tournamentId, Country country, int shard)`.
- **`leaderboard/CountryScore.java`:** entity for `country_scores`, so Hibernate validates the table. It also holds `SHARDS = 16` and the pure `static int shardOf(long userId)` = `userId % SHARDS`.
- **`leaderboard/CountryScoreRepository.java`:**
  - `int addPoint(long userId, LocalDate date, int shard)`: the native upsert in Counting a point.
  - `List<CountryLeaderboardEntry> findTotals(long tournamentId)`: JPQL, `SUM(score)` grouped by country.
- **`tournament/group/TournamentScorer.java`:** when `ParticipationRepository.addPoint` returns 1, also call `CountryScoreRepository.addPoint(userId, date, CountryScore.shardOf(userId))`. When it returns 0, the country total isn't touched.
- **`leaderboard/CountryRanking.java`:** pure class. `static List<CountryLeaderboardEntry> of(List<CountryLeaderboardEntry> totals)` adds the missing countries with 0, then sorts by score, highest first, and by `Country` order on ties (Open Questions 2 and 3).
- **`leaderboard/CountryLeaderboardEntry.java`** `(Country country, long score)` and **`CountryLeaderboardResponse.java`** `(long tournamentId, List<CountryLeaderboardEntry> entries)`: records, as in `api-contract.md`.
- **`common/ErrorCode.java`:** add `TOURNAMENT_NOT_FOUND` (404, "No tournament exists with this id."), with **`leaderboard/TournamentNotFoundException.java`**.
- **`leaderboard/CountryLeaderboardService.java`:** `leaderboardOf(long tournamentId)`, `@Transactional(readOnly = true)`: `existsById`, or `TournamentNotFoundException`; then `findTotals`; then `CountryRanking.of`.
- **`leaderboard/CountryLeaderboardController.java`:** `GET /api/v1/tournaments/{tournamentId}/country-leaderboard`, `@PathVariable @Positive long tournamentId`.
- **`context/api-contract.md`:**
  - drop the ⚠️ OQ 15 markers;
  - Conventions: the `last_scored_at` tie rule covers groups only, and equal country totals follow the `Country` order.
- **`context/project-overview.md`:**
  - Open Questions 9 and 15 become **Decided**.
  - Open Question 11 gains the country counter next to Scoring.
  - The "Extra data source" line in Tech Stack says none is used.
- **`context/docs/manual-api-testing.md`:** rewrite the Phase 10 section so it runs as is after Phase 09, with exact expected totals. Drop the country leaderboard from the intro's list of open questions.
- **Tests:**
  - `leaderboard/CountryRankingTest.java` (pure): no totals → five zeros in `Country` order; some countries missing; highest first; ties in `Country` order; totals above the `int` range.
  - `leaderboard/CountryScoreTest.java` (pure): `shardOf` at 1, 15, 16 and 17, and always within 0–15.
  - `leaderboard/CountryLeaderboardServiceTest.java`: an unknown tournament throws and reads no totals; a known one returns the ranked totals.
  - `leaderboard/CountryLeaderboardControllerTest.java` (`@WebMvcTest`): exact JSON, 404 `TOURNAMENT_NOT_FOUND`, 400 for `0`, `-1` and `abc`.
  - `tournament/group/TournamentScorerTest.java`: a counted point also goes to the user's shard; a point that isn't counted (0 rows) never reaches the country total; neither does a level-up from 20:00 UTC, or one at level 20 or below.
  - `leaderboard/CountryLeaderboardIT.java` (Testcontainers, fixed `Clock`):
    - a tournament with no points → five zeros;
    - totals add up across several groups, and across shards;
    - level-ups in a waiting group add nothing;
    - real-time: the read right after each level-up shows it;
    - another tournament's points aren't counted;
    - a rolled-back level-up adds to neither the score nor the total;
    - **concurrency:** the first points of a tournament, sent in parallel by members of one country on the same shard → no request fails and no point is lost. This is the moment the counter row is created;
    - **concurrency:** parallel level-ups by every member of several started groups → each country's total equals `SUM(score)` over its participations, and the expected number.
  - `DatabaseCleaner`: clear `country_scores` before `tournaments`.

## Contract

Endpoint 7, `GET /api/v1/tournaments/{tournamentId}/country-leaderboard`, as `api-contract.md` already defines it. No request body.

```json
{
  "tournamentId": 1,
  "entries": [
    { "country": "FRANCE", "score": 120 },
    { "country": "TURKEY", "score": 97 },
    { "country": "UNITED_STATES", "score": 97 },
    { "country": "GERMANY", "score": 12 },
    { "country": "UNITED_KINGDOM", "score": 0 }
  ]
}
```

Turkey and the United States are tied, so they follow the `Country` order.

| Input | Result |
| --- | --- |
| A tournament, running or past | `200`, always five entries |
| A tournament nobody has scored in yet | `200`, five entries with score 0 |
| An unknown id | `404` `TOURNAMENT_NOT_FOUND` |
| `0`, negative or not a number | `400` `VALIDATION_FAILED` |

## Schema

```sql
CREATE TABLE IF NOT EXISTS country_scores (
    tournament_id BIGINT      NOT NULL,
    country       VARCHAR(20) NOT NULL,
    shard         INT         NOT NULL,
    score         BIGINT      NOT NULL,
    PRIMARY KEY (tournament_id, country, shard),
    CONSTRAINT fk_country_scores_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT chk_country_scores_score CHECK (score >= 0),
    CONSTRAINT chk_country_scores_country CHECK (country IN ('TURKEY', 'UNITED_STATES', 'UNITED_KINGDOM', 'FRANCE', 'GERMANY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
```

- Each country's total is split over 16 rows ("shards"), and the total is their sum.
- A tournament has at most 5 × 16 = 80 rows. A row is created by its first point.
- The table can always be rebuilt from `participations`, which stays the record of every score.

## Counting a point

```sql
INSERT INTO country_scores (tournament_id, country, shard, score)
SELECT p.tournament_id, p.country, :shard, 1
FROM participations p JOIN tournaments t ON t.id = p.tournament_id
WHERE t.tournament_date = :date AND p.user_id = :userId
ON DUPLICATE KEY UPDATE score = country_scores.score + 1
```

- It runs only after the participation's own update returned 1. So only started groups count, and only before 20:00 UTC: the rules from Phase 08 aren't repeated here.
- The country comes from the participation, never from the client.
- The affected-row count is 1 for an insert and 2 for an update, so the caller must not compare it with 1. 0 would mean the participation disappeared: that is a bug, and throws `IllegalStateException`.

## Concurrency

The invariant: at every commit, a country's total equals the sum of its users' tournament scores (C2). N parallel level-ups in started groups add exactly N.

- **Same transaction** as level, coins and score. All four change together, or none does.
- **Atomic add.** `score + 1` runs under the counter row's lock. Nothing is read in Java and written back.
- **Why 16 shards.** With one row per country, every scoring level-up of a country waits for the same row until the previous one commits. With 16, two players of a country wait for each other only when they share a shard. User ids are sequential, so `userId % 16` spreads them evenly. The read sums whatever shards exist, so the number can be changed at any time. Phase 14's load test can tune it.
- **The counter lock is the last lock taken.** Nothing else is locked or queried after it, so it is held only until the commit. A level-up that holds a counter row never waits for anything, so it can't be part of a deadlock cycle with entries or other level-ups.
- **Read committed**, from `UserService.levelUp`: the upsert's `SELECT` takes no locks.
- **Creating the row.** Parallel first points on one shard all try to insert the same key. One inserts, the others wait and then add 1. `TournamentService` already had to handle MySQL deadlocks on a racing upsert, so this moment gets its own parallel test. If that test shows deadlocks, the fallback is to create the 80 rows together with the tournament row.

## Performance

- **Read:** one primary-key lookup on `tournaments`, then at most 80 neighbouring rows through the primary key of `country_scores`. The cost doesn't grow with the number of players.
- **Write:** one extra primary-key upsert per counted point. Level-ups that score nothing, the common case, do no extra work.
- **No locks on read.** The totals come from one statement, so they are one consistent snapshot, and it includes every level-up committed before it.

## Open Questions

All settled on 2026-12-13, as recommended.

1. **Where the country totals come from** (the rest of project Open Question 9).
   - **Options:**
     - (a) MySQL counters split over 16 rows per country, updated in the level-up's transaction.
     - (b) One MySQL counter row per country, updated in the level-up's transaction.
     - (c) No counter: `SUM(score)` over the tournament's participations on every read.
     - (d) Redis: a sorted set per tournament. It needs its own phase before this one, with a container, an init script and rebuild logic.
   - **Recommended:** (a). It is exact at every commit, cheap to read, and needs no new service. (b) is simpler, but makes a whole country's scoring level-ups queue for one row. (c) is the simplest, but each read gets slower with every player who enters. (d) is fast, but can disagree with MySQL after a crash between the two writes.
   - **Decided: (a).** MySQL counters, 16 rows per country, updated in the level-up's transaction. No Redis.
   - **Status:** Decided

2. **Which groups count, and countries without points** (project Open Question 15).
   - **Options:**
     - (a) Started groups only, and always list all five countries, with 0 for a country without points.
     - (b) Started groups only, and list only the countries that have points.
   - **Recommended:** (a). The response always has the same shape. Waiting groups can't have points anyway, since Phase 08 only scores started groups.
   - **Decided: (a).** Started groups only, and always all five countries.
   - **Status:** Decided

3. **Ties between countries.** The group tie rule uses one user's `last_scored_at`, which a country total doesn't have.
   - **Options:**
     - (a) A fixed order: the `Country` enum's, which is the brief's (Turkey, United States, United Kingdom, France, Germany).
     - (b) Whichever country reached the total first. This needs a time on each counter row.
   - **Recommended:** (a). Countries win no reward, so a tie only affects display. With (b), the latest time over 16 shards would have to be read and compared as well.
   - **Decided: (a).** The `Country` enum's order.
   - **Status:** Decided

## Out of Scope

- The group leaderboard: Phase 09, already built.
- Freezing totals at 20:00 UTC as a separate step. Scoring stops by the clock, so the totals stop with it. Phase 12 settles ranks and unfilled groups.
- Filling `country_scores` for tournaments played before this phase. Compose keeps no MySQL data between runs, so there are none.
- A cache in front of the read. Phase 14 measures whether one is needed.

## Notes

- Scope: the counter table, its update in the level-up, and the country leaderboard endpoint. One spec, because the counter can only be seen through the endpoint, and both are small.
- Depends on: Phase 08 (`TournamentScorer`, `ParticipationRepository.addPoint`), Phase 06 (`tournaments`), Phase 03 (error shape).
- Constraints:
  - Every table is created in `mysql-db-dump.sql`; Hibernate validates the new mapping.
  - Never read-modify-write a total in Java.
  - `CountryRanking` imports nothing from Spring, JPA or I/O.
  - Controllers never touch repositories.
  - `StatusController` stays untouched.
  - Look up with Context7: an `@Embeddable` record with an enum field as `@EmbeddedId`, and a JPQL constructor expression with `SUM` and `GROUP BY` on an embedded id's field.
- Verification:
  - `./mvnw spotless:apply && ./mvnw verify` passes, Phase 07's to 09's tests included.
  - The two parallel tests repeated 15 times without a failure.
  - On a fresh stack: the Phase 07 to 10 sections of `context/docs/manual-api-testing.md`, in order.
  - `EXPLAIN` on the totals query with a few thousand rows in `country_scores`: it uses the primary key, with no full scan. Then stop the stack.
  - `git diff --exit-code main -- src/main/java/com/dreamgames/backendengineeringcasestudy/controller/StatusController.java`: no change.
- **Deviations recorded during implementation:**
  - Review finding 2: `CLAUDE.md` and `coding-standards.md` now say MySQL is the only data source, and the deferred "Redis leaderboards" line is gone from `todo.md`. The Goals didn't list these files.
  - `manual-api-testing.md`: the Setup section also changed. It now has zsh users run `setopt interactivecomments`, and its `docker compose` commands carry no comments. Pasted `#` comments broke them in zsh.

## History
