package com.dreamgames.backendengineeringcasestudy.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.BatchInsert;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import({TestcontainersConfiguration.class, DatabaseCleaner.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QueryPlanIT {

    private static final int USERS = 20_000;
    private static final int GROUPS_PER_DAY = 2_000;
    private static final int FULL_GROUPS_DAY_TWO = 1_800;
    private static final int OPEN_GROUP_MEMBERS = 4;
    private static final int GROUP_SIZE = 5;
    private static final int SHARDS = 16;
    private static final long DAY_ONE = 1;
    private static final long DAY_TWO = 2;
    // day one: users 1..10,000; day two: the next 9,800, the rest never entered
    private static final int DAY_ONE_USERS = GROUPS_PER_DAY * GROUP_SIZE;
    private static final int DAY_TWO_FULL_USERS = FULL_GROUPS_DAY_TWO * GROUP_SIZE;
    private static final int DAY_TWO_OPEN_USERS = (GROUPS_PER_DAY - FULL_GROUPS_DAY_TWO) * OPEN_GROUP_MEMBERS;
    private static final Set<String> CHECKED_TABLES =
            Set.of("users", "participations", "tournament_groups", "country_scores");
    private static final Map<String, String> ALIASES = Map.of(
            "p", "participations", "u", "users", "t", "tournaments", "g", "tournament_groups", "s", "country_scores");

    private static final long SOME_USER = 12_345;
    private static final long SOME_GROUP = 2_468;
    private static final long SOME_PARTICIPATION = 15_000;
    private static final long OPEN_GROUP = 3_900;
    private static final long OPEN_PARTICIPATION = 19_500;
    private static final String RESULTS_FINAL = "2026-12-12 20:01:00";
    private static final String TODAY = "2026-12-12";
    private static final String NOW = "2026-12-12 10:20:00";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeAll
    void fillTheDatabase() {
        databaseCleaner.clean();
        jdbcTemplate.update("INSERT INTO tournaments (id, tournament_date, starts_at, ends_at) VALUES"
                + " (1, '2026-12-11', '2026-12-11 00:00:00', '2026-12-11 20:00:00'),"
                + " (2, '2026-12-12', '2026-12-12 00:00:00', '2026-12-12 20:00:00')");
        BatchInsert.insert(jdbcTemplate, "users (id, username, level, coins, country)", USERS, i -> {
            int id = i + 1;
            return "(" + id + ", 'plan_" + id + "', 20, 5000, '" + countryOf(id) + "')";
        });
        BatchInsert.insert(
                jdbcTemplate,
                "tournament_groups (id, tournament_id, member_count, started_at)",
                2 * GROUPS_PER_DAY,
                i -> {
                    int id = i + 1;
                    boolean open = id > GROUPS_PER_DAY + FULL_GROUPS_DAY_TWO;
                    String startedAt = open ? "NULL" : "'2026-12-1" + (id <= GROUPS_PER_DAY ? 1 : 2) + " 09:00:00'";
                    int members = open ? OPEN_GROUP_MEMBERS : GROUP_SIZE;
                    return "(" + id + ", " + (id <= GROUPS_PER_DAY ? 1 : 2) + ", " + members + ", " + startedAt + ")";
                });
        BatchInsert.insert(
                jdbcTemplate,
                "participations (id, tournament_id, group_id, user_id, country, score, last_scored_at)",
                DAY_ONE_USERS + DAY_TWO_FULL_USERS + DAY_TWO_OPEN_USERS,
                i -> participation(i + 1));
        BatchInsert.insert(
                jdbcTemplate,
                "country_scores (tournament_id, country, shard, score)",
                2 * Country.values().length * SHARDS,
                i -> {
                    int tournament = i / (Country.values().length * SHARDS) + 1;
                    Country country = Country.values()[i / SHARDS % Country.values().length];
                    return "(" + tournament + ", '" + country + "', " + i % SHARDS + ", " + (i % 9 + 1) + ")";
                });
        jdbcTemplate.execute("ANALYZE TABLE users, tournaments, tournament_groups, participations, country_scores");
    }

    @AfterAll
    void emptyTheDatabase() {
        databaseCleaner.clean();
    }

    @Test
    void groupLeaderboardReadsTheGroupsRowsByKey() {
        // mirrors ParticipationRepository.findGroupEntries
        List<Map<String, Object>> plan = explain(
                "SELECT u.id, u.username, p.country, p.score FROM participations p"
                        + " JOIN users u ON u.id = p.user_id"
                        + " WHERE p.group_id = ? ORDER BY p.score DESC, p.last_scored_at, p.id",
                SOME_GROUP);
        assertAccess(plan, "participations", "uk_participations_group_country");
        assertAccess(plan, "users", "PRIMARY");
    }

    @Test
    void latestParticipationIdReadsOneUsersRowsByKey() {
        // mirrors ParticipationRepository.findLatestParticipationId
        List<Map<String, Object>> plan =
                explain("SELECT id FROM participations WHERE user_id = ? ORDER BY id DESC LIMIT 1", SOME_USER);
        assertAccess(plan, "participations", "idx_participations_user");
    }

    @Test
    void lastEntryReadsOneUsersRowsByKey() {
        // mirrors ParticipationRepository.findLastEntry
        List<Map<String, Object>> plan = explain(
                "SELECT p.id, p.group_id, t.ends_at, g.started_at, p.reward_claimed_at FROM participations p"
                        + " JOIN tournaments t ON t.id = p.tournament_id"
                        + " JOIN tournament_groups g ON g.id = p.group_id"
                        + " WHERE p.user_id = ? ORDER BY p.id DESC LIMIT 1",
                SOME_USER);
        assertAccess(plan, "participations", "idx_participations_user");
        assertAccess(plan, "tournament_groups", "PRIMARY");
    }

    @Test
    void alreadyEnteredUsesTheTournamentUserKey() {
        // mirrors ParticipationRepository.existsByTournamentIdAndUserId
        List<Map<String, Object>> plan = explain(
                "SELECT p.id FROM participations p WHERE p.tournament_id = ? AND p.user_id = ? LIMIT 1",
                DAY_TWO,
                SOME_USER);
        assertAccess(plan, "participations", "uk_participations_tournament_user");
    }

    @Test
    void rankParticipationUsesTheTournamentUserKey() {
        // mirrors ParticipationRepository.findByTournamentIdAndUserId
        List<Map<String, Object>> plan = explain(
                "SELECT p.id, p.group_id, p.score FROM participations p WHERE p.tournament_id = ? AND p.user_id = ?",
                DAY_TWO,
                SOME_USER);
        assertAccess(plan, "participations", "uk_participations_tournament_user");
    }

    @Test
    void scoringReachesTheUsersRowByKey() {
        // mirrors ParticipationRepository.addPoint
        List<Map<String, Object>> plan = explain(
                "UPDATE participations p"
                        + " JOIN tournaments t ON t.id = p.tournament_id"
                        + " JOIN tournament_groups g ON g.id = p.group_id"
                        + " SET p.score = p.score + 1, p.last_scored_at = ?"
                        + " WHERE t.tournament_date = ? AND p.user_id = ? AND g.started_at IS NOT NULL",
                NOW,
                TODAY,
                SOME_USER);
        assertAccess(plan, "tournaments", "uk_tournaments_date");
        assertAccess(plan, "participations", "uk_participations_tournament_user");
        assertAccess(plan, "tournament_groups", "PRIMARY");
    }

    @Test
    void refundReachesEveryRowByPrimaryKey() {
        // mirrors ParticipationRepository.refund
        List<Map<String, Object>> plan = explain(
                "UPDATE participations p"
                        + " JOIN tournaments t ON t.id = p.tournament_id"
                        + " JOIN tournament_groups g ON g.id = p.group_id"
                        + " JOIN users u ON u.id = p.user_id"
                        + " SET u.coins = u.coins + 1000, p.refunded_at = ?"
                        + " WHERE p.id = ? AND p.refunded_at IS NULL"
                        + " AND g.started_at IS NULL AND t.ends_at <= ?",
                RESULTS_FINAL,
                OPEN_PARTICIPATION,
                RESULTS_FINAL);
        assertAccess(plan, "participations", "PRIMARY");
        assertAccess(plan, "tournament_groups", "PRIMARY");
        assertAccess(plan, "users", "PRIMARY");
    }

    @Test
    void claimReachesEveryRowByPrimaryKey() {
        // mirrors ParticipationRepository.claimReward
        List<Map<String, Object>> plan = explain(
                "UPDATE participations p JOIN users u ON u.id = p.user_id"
                        + " SET u.coins = u.coins + 10000, p.reward_claimed_at = ?"
                        + " WHERE p.id = ? AND p.reward_claimed_at IS NULL",
                NOW,
                SOME_PARTICIPATION);
        assertAccess(plan, "participations", "PRIMARY");
        assertAccess(plan, "users", "PRIMARY");
    }

    @Test
    void countryPointFindsTheParticipationByKey() {
        // mirrors CountryScoreRepository.addPoint
        List<Map<String, Object>> plan = explain(
                "INSERT INTO country_scores (tournament_id, country, shard, score)"
                        + " SELECT p.tournament_id, p.country, ?, 1"
                        + " FROM participations p JOIN tournaments t ON t.id = p.tournament_id"
                        + " WHERE t.tournament_date = ? AND p.user_id = ?"
                        + " ON DUPLICATE KEY UPDATE score = country_scores.score + 1",
                3,
                TODAY,
                SOME_USER);
        assertAccess(plan, "participations", "uk_participations_tournament_user");
    }

    @Test
    void countryTotalsReadOneTournamentsCounters() {
        // mirrors CountryScoreRepository.findTotals
        List<Map<String, Object>> plan = explain(
                "SELECT s.country, SUM(s.score) FROM country_scores s WHERE s.tournament_id = ? GROUP BY s.country",
                DAY_TWO);
        assertAccess(plan, "country_scores", "PRIMARY");
    }

    @Test
    void openGroupWalksTheLanesIndex() {
        // mirrors TournamentGroupRepository.findOpenGroupWithout
        List<Map<String, Object>> plan = explain(
                "SELECT g.id FROM tournament_groups g"
                        + " WHERE g.tournament_id = ? AND g.lane = ? AND g.started_at IS NULL"
                        + " AND NOT EXISTS (SELECT 1 FROM participations p"
                        + " WHERE p.group_id = g.id AND p.country = ?)"
                        + " ORDER BY g.id LIMIT 1",
                DAY_TWO,
                0,
                Country.GERMANY.name());
        assertAccess(plan, "tournament_groups", "idx_tournament_groups_lane");
        assertAccess(plan, "participations", "uk_participations_group_country");
    }

    @Test
    void openLaneHintWalksTheOpenGroupsIndex() {
        // mirrors TournamentGroupRepository.findOpenLaneWithout
        List<Map<String, Object>> plan = explain(
                "SELECT g.lane FROM tournament_groups g"
                        + " WHERE g.tournament_id = ? AND g.started_at IS NULL"
                        + " AND NOT EXISTS (SELECT 1 FROM participations p"
                        + " WHERE p.group_id = g.id AND p.country = ?)"
                        + " ORDER BY g.id LIMIT 1",
                DAY_TWO,
                Country.GERMANY.name());
        assertAccess(plan, "tournament_groups", "idx_tournament_groups_open");
        assertAccess(plan, "participations", "uk_participations_group_country");
    }

    @Test
    void tournamentByDateUsesTheDateKey() {
        // mirrors TournamentRepository.findByDate
        List<Map<String, Object>> plan =
                explain("SELECT t.id, t.starts_at, t.ends_at FROM tournaments t WHERE t.tournament_date = ?", TODAY);
        assertAccess(plan, "tournaments", "uk_tournaments_date");
    }

    @Test
    void userAndGroupWritesUseThePrimaryKey() {
        // mirrors UserRepository.levelUp, findByIdForUpdate and chargeFee
        assertAccess(
                explain("UPDATE users SET level = level + 1, coins = coins + 25 WHERE id = ?", SOME_USER),
                "users",
                "PRIMARY");
        assertAccess(explain("SELECT id, coins FROM users WHERE id = ? FOR UPDATE", SOME_USER), "users", "PRIMARY");
        assertAccess(
                explain("UPDATE users SET coins = coins - 1000 WHERE id = ? AND coins >= 1000", SOME_USER),
                "users",
                "PRIMARY");
        // mirrors TournamentGroupRepository.addMember and markStarted
        assertAccess(
                explain("UPDATE tournament_groups SET member_count = member_count + 1 WHERE id = ?", SOME_GROUP),
                "tournament_groups",
                "PRIMARY");
        assertAccess(
                explain(
                        "UPDATE tournament_groups g SET g.started_at = ?"
                                + " WHERE g.id = ? AND g.member_count = ? AND g.started_at IS NULL"
                                + " AND EXISTS (SELECT 1 FROM tournaments t"
                                + " WHERE t.id = g.tournament_id AND t.ends_at > ?)",
                        NOW,
                        OPEN_GROUP,
                        OPEN_GROUP_MEMBERS,
                        NOW),
                "tournament_groups",
                "PRIMARY");
    }

    private List<Map<String, Object>> explain(String sql, Object... args) {
        List<Map<String, Object>> plan = jdbcTemplate.queryForList("EXPLAIN " + sql, args);
        for (Map<String, Object> row : plan) {
            // an INSERT's own target row reports ALL; it is not a read
            boolean insertTarget = "INSERT".equals(row.get("select_type"));
            if (CHECKED_TABLES.contains(tableOf(row)) && !insertTarget) {
                assertThat(row.get("type")).as("full scan in %s", row).isNotEqualTo("ALL");
            }
        }
        return plan;
    }

    private static void assertAccess(List<Map<String, Object>> plan, String table, String key) {
        assertThat(plan).as("plan %s", plan).anySatisfy(row -> {
            assertThat(tableOf(row)).isEqualTo(table);
            assertThat(row.get("key")).isEqualTo(key);
        });
    }

    // an "Impossible WHERE" row has no table
    private static String tableOf(Map<String, Object> row) {
        Object table = row.get("table");
        return table == null ? "" : ALIASES.getOrDefault(table.toString(), table.toString());
    }

    private String participation(int id) {
        if (id <= DAY_ONE_USERS) {
            return participationRow(id, DAY_ONE, (id - 1) / GROUP_SIZE + 1, id, true);
        }
        int dayTwo = id - DAY_ONE_USERS - 1;
        long group = dayTwo < DAY_TWO_FULL_USERS
                ? GROUPS_PER_DAY + dayTwo / GROUP_SIZE + 1
                : GROUPS_PER_DAY + FULL_GROUPS_DAY_TWO + (dayTwo - DAY_TWO_FULL_USERS) / OPEN_GROUP_MEMBERS + 1;
        return participationRow(id, DAY_TWO, group, id, dayTwo < DAY_TWO_FULL_USERS);
    }

    private static String participationRow(int id, long tournament, long group, int userId, boolean started) {
        int score = started ? userId % 7 : 0;
        String scoredAt = score > 0 ? "'2026-12-1" + (tournament == DAY_ONE ? 1 : 2) + " 10:00:00'" : "NULL";
        return "(" + id + ", " + tournament + ", " + group + ", " + userId + ", '" + countryOf(userId) + "', " + score
                + ", " + scoredAt + ")";
    }

    // the user's country, so each group holds one of each
    private static Country countryOf(int userId) {
        int openStart = DAY_ONE_USERS + DAY_TWO_FULL_USERS;
        if (userId > openStart && userId <= openStart + DAY_TWO_OPEN_USERS) {
            return Country.values()[(userId - openStart - 1) % OPEN_GROUP_MEMBERS];
        }
        return Country.values()[(userId - 1) % GROUP_SIZE];
    }
}
