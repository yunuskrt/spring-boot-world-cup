package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.UserService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class CountryLeaderboardIT {

    private static final String LEADERBOARD = "/api/v1/tournaments/{tournamentId}/country-leaderboard";
    private static final long TIMEOUT_SECONDS = 30;
    private static final int GROUPS = 8;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private UserService userService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long tournamentId;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        tournamentId = tournamentService.currentTournament().orElseThrow().id();
    }

    @Test
    void aTournamentWithoutPointsListsFiveZeros() {
        CountryLeaderboardResponse response = leaderboardOf(tournamentId);

        assertThat(response.tournamentId()).isEqualTo(tournamentId);
        assertThat(response.entries()).isEqualTo(CountryRanking.of(List.of()));
    }

    @Test
    void totalsAddUpAcrossGroupsAndShards() {
        startedGroup(1);
        startedGroup(2);
        startedGroup(3);
        levelUp(idOf(1, Country.FRANCE), 2);
        levelUp(idOf(2, Country.FRANCE), 1);
        levelUp(idOf(3, Country.FRANCE), 4);
        levelUp(idOf(2, Country.TURKEY), 5);

        assertThat(shardsOf(Country.FRANCE)).isEqualTo(3);
        assertThat(leaderboardOf(tournamentId).entries())
                .containsExactly(
                        entry(Country.FRANCE, 7),
                        entry(Country.TURKEY, 5),
                        entry(Country.UNITED_STATES, 0),
                        entry(Country.UNITED_KINGDOM, 0),
                        entry(Country.GERMANY, 0));
    }

    @Test
    void levelUpsInAWaitingGroupAddNothing() {
        long waiting = idOf(1, Country.GERMANY);
        join(waiting, Country.GERMANY);

        levelUp(waiting, 3);

        assertThat(leaderboardOf(tournamentId).entries()).containsOnly(zeros());
    }

    @Test
    void theNextReadShowsEveryLevelUp() {
        startedGroup(1);

        levelUp(idOf(1, Country.GERMANY), 1);
        assertThat(leaderboardOf(tournamentId).entries()).startsWith(entry(Country.GERMANY, 1));

        levelUp(idOf(1, Country.UNITED_KINGDOM), 2);
        assertThat(leaderboardOf(tournamentId).entries())
                .startsWith(entry(Country.UNITED_KINGDOM, 2), entry(Country.GERMANY, 1));
    }

    @Test
    void eachTournamentCountsOnlyItsOwnPoints() {
        long yesterday = insertYesterdayWithPoints(Country.TURKEY, 9);
        startedGroup(1);
        levelUp(idOf(1, Country.FRANCE), 1);

        assertThat(leaderboardOf(tournamentId).entries())
                .startsWith(entry(Country.FRANCE, 1), entry(Country.TURKEY, 0));
        assertThat(leaderboardOf(yesterday).entries())
                .startsWith(entry(Country.TURKEY, 9), entry(Country.UNITED_STATES, 0));
    }

    @Test
    void aRolledBackLevelUpAddsNeitherAScoreNorATotal() {
        startedGroup(1);
        long member = idOf(1, Country.TURKEY);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            userService.levelUp(member);
            status.setRollbackOnly();
        });

        assertThat(participationScores(Country.TURKEY)).isZero();
        assertThat(leaderboardOf(tournamentId).entries()).containsOnly(zeros());
    }

    @Test
    void unknownTournamentGetsNotFound() {
        restClient
                .get()
                .uri(LEADERBOARD, tournamentId + 1)
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("TOURNAMENT_NOT_FOUND");
    }

    @Test
    void parallelFirstPointsOnOneShardAreAllCounted() throws Exception {
        List<Callable<Object>> calls = new ArrayList<>();
        for (int group = 1; group <= GROUPS; group++) {
            long sameShard = 1_000L + (long) group * CountryScore.SHARDS;
            startedGroup(group, sameShard);
            calls.add(() -> userService.levelUp(sameShard));
        }

        for (int round = 0; round < 10; round++) {
            jdbcTemplate.update("DELETE FROM country_scores");

            runInParallel(calls);

            assertThat(shardsOf(Country.TURKEY)).isEqualTo(1);
            assertThat(leaderboardOf(tournamentId).entries()).startsWith(entry(Country.TURKEY, GROUPS));
        }
    }

    @Test
    void parallelLevelUpsKeepTotalsEqualToTheMembersScores() throws Exception {
        List<Callable<Object>> calls = new ArrayList<>();
        for (int group = 1; group <= GROUPS; group++) {
            startedGroup(group);
            for (Country country : Country.values()) {
                long member = idOf(group, country);
                for (int i = 0; i <= country.ordinal(); i++) {
                    calls.add(() -> userService.levelUp(member));
                }
            }
        }

        runInParallel(calls);

        List<CountryLeaderboardEntry> entries = leaderboardOf(tournamentId).entries();
        assertThat(entries)
                .containsExactly(
                        entry(Country.GERMANY, 5 * GROUPS),
                        entry(Country.FRANCE, 4 * GROUPS),
                        entry(Country.UNITED_KINGDOM, 3 * GROUPS),
                        entry(Country.UNITED_STATES, 2 * GROUPS),
                        entry(Country.TURKEY, GROUPS));
        assertThat(entries)
                .allSatisfy(entry ->
                        assertThat(participationScores(entry.country())).isEqualTo(entry.score()));
    }

    // ids are 1, 2, 3, ... so every group's members land on other shards
    private static long idOf(int group, Country country) {
        return (long) (group - 1) * Country.values().length + country.ordinal() + 1;
    }

    private void startedGroup(int group) {
        startedGroup(group, idOf(group, Country.TURKEY));
    }

    private void startedGroup(int group, long turkishMember) {
        join(turkishMember, Country.TURKEY);
        for (Country country : Country.values()) {
            if (country != Country.TURKEY) {
                join(idOf(group, country), country);
            }
        }
    }

    private void join(long userId, Country country) {
        jdbcTemplate.update(
                "INSERT INTO users (id, username, level, coins, country) VALUES (?, ?, 20, 5000, ?)",
                userId,
                "member_" + userId,
                country.name());
        matchmaker.join(tournamentId, userId, country);
    }

    private void levelUp(long userId, int times) {
        for (int i = 0; i < times; i++) {
            restClient
                    .post()
                    .uri("/api/v1/users/{userId}/level-ups", userId)
                    .exchange()
                    .expectStatus()
                    .isOk();
        }
    }

    private long insertYesterdayWithPoints(Country country, long score) {
        jdbcTemplate.update("INSERT INTO tournaments (tournament_date, starts_at, ends_at)"
                + " VALUES ('2026-12-11', '2026-12-11 00:00:00', '2026-12-11 20:00:00')");
        long yesterday = jdbcTemplate.queryForObject(
                "SELECT id FROM tournaments WHERE tournament_date = '2026-12-11'", Long.class);
        jdbcTemplate.update(
                "INSERT INTO country_scores (tournament_id, country, shard, score) VALUES (?, ?, 0, ?)",
                yesterday,
                country.name(),
                score);
        return yesterday;
    }

    private void runInParallel(List<Callable<Object>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> call : calls) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            for (Future<Object> future : futures) {
                future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private CountryLeaderboardResponse leaderboardOf(long id) {
        return restClient
                .get()
                .uri(LEADERBOARD, id)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(CountryLeaderboardResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private int shardsOf(Country country) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM country_scores WHERE tournament_id = ? AND country = ?",
                Integer.class,
                tournamentId,
                country.name());
    }

    private long participationScores(Country country) {
        return jdbcTemplate.queryForObject(
                "SELECT SUM(score) FROM participations WHERE tournament_id = ? AND country = ?",
                Long.class,
                tournamentId,
                country.name());
    }

    private static CountryLeaderboardEntry[] zeros() {
        return CountryRanking.of(List.of()).toArray(CountryLeaderboardEntry[]::new);
    }

    private static CountryLeaderboardEntry entry(Country country, long score) {
        return new CountryLeaderboardEntry(country, score);
    }
}
