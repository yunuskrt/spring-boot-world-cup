package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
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

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class RewardClaimIT {

    private static final long TIMEOUT_SECONDS = 30;
    private static final long START_COINS = 5_000;
    private static final long LEVEL_UP_COINS = 25;
    private static final int PARALLEL_REQUESTS = 20;
    private static final String NOW = "2026-12-12 10:15:30.000000";

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long yesterday;
    private int userSequence;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        yesterday = tournament("2026-12-11", "2026-12-11 20:00:00");
    }

    @Test
    void everyPlaceClaimsAndOnlyTheFirstTwoGetCoins() {
        List<User> members = startedGroup(yesterday, 5, 4, 3, 2, 1);

        assertThat(claimOk(members.get(0)).coins()).isEqualTo(START_COINS + 10_000);
        assertThat(claimOk(members.get(1)).coins()).isEqualTo(START_COINS + 5_000);
        for (User member : members.subList(2, 5)) {
            assertThat(claimOk(member).coins()).isEqualTo(START_COINS);
        }
        for (User member : members) {
            assertThat(claimedAt(member, yesterday)).isEqualTo(NOW);
        }
    }

    @Test
    void aTieGoesToWhoReachedTheScoreFirst() {
        List<User> members = startedGroup(yesterday, 3, 3, 0, 0, 0);
        jdbcTemplate.update(
                "UPDATE participations SET last_scored_at = '2026-12-11 09:00:00' WHERE user_id = ?",
                members.get(1).getId());
        jdbcTemplate.update(
                "UPDATE participations SET last_scored_at = '2026-12-11 10:00:00' WHERE user_id = ?",
                members.get(0).getId());

        assertThat(claimOk(members.get(1)).coins()).isEqualTo(START_COINS + 10_000);
        assertThat(claimOk(members.get(0)).coins()).isEqualTo(START_COINS + 5_000);
    }

    @Test
    void resultsThatAreNotFinalYetCannotBeClaimed() {
        long justEnded = tournament("2026-12-10", "2026-12-12 10:15:00");
        List<User> members = startedGroup(justEnded, 5, 4, 3, 2, 1);

        expectRejection(members.get(0), "TOURNAMENT_NOT_ENDED");
        assertThat(coinsOf(members.get(0))).isEqualTo(START_COINS);
    }

    @Test
    void resultsAreFinalExactlyOneGracePeriodAfterTheEnd() {
        long finalNow = tournament("2026-12-10", "2026-12-12 10:14:30");
        List<User> members = startedGroup(finalNow, 5, 4, 3, 2, 1);

        assertThat(claimOk(members.get(0)).coins()).isEqualTo(START_COINS + 10_000);
    }

    @Test
    void aClaimPaysAPendingRefundThenHasNothingLeft() {
        User user = newUser(Country.FRANCE, 4_000);
        matchmaker.join(yesterday, user.getId(), user.getCountry());

        assertThat(claimOk(user).coins()).isEqualTo(5_000);
        expectRejection(user, "NO_REWARD_TO_CLAIM");
        assertThat(coinsOf(user)).isEqualTo(5_000);
    }

    @Test
    void aUserWhoNeverEnteredHasNothingToClaim() {
        User user = newUser(Country.FRANCE, START_COINS);

        expectRejection(user, "NO_REWARD_TO_CLAIM");
        claim(999_999)
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("USER_NOT_FOUND");
    }

    @Test
    void aSecondClaimChangesNothingForFirstOrFourthPlace() {
        List<User> members = startedGroup(yesterday, 5, 4, 3, 2, 1);
        claimOk(members.get(0));
        claimOk(members.get(3));

        expectRejection(members.get(0), "REWARD_ALREADY_CLAIMED");
        expectRejection(members.get(3), "REWARD_ALREADY_CLAIMED");
        assertThat(coinsOf(members.get(0))).isEqualTo(START_COINS + 10_000);
        assertThat(coinsOf(members.get(3))).isEqualTo(START_COINS);
    }

    @Test
    void onlyTheNewestTournamentIsClaimed() {
        long dayBefore = tournament("2026-12-10", "2026-12-10 20:00:00");
        User player = startedGroup(dayBefore, 5, 4, 3, 2, 1).get(0);
        startedGroup(yesterday, player, 4, 5, 3, 2, 1);

        assertThat(claimOk(player).coins()).isEqualTo(START_COINS + 5_000);
        expectRejection(player, "REWARD_ALREADY_CLAIMED");
        assertThat(claimedAt(player, yesterday)).isEqualTo(NOW);
        assertThat(claimedAt(player, dayBefore)).isNull();
    }

    @Test
    void parallelClaimsPayExactlyOnce() throws Exception {
        User first = startedGroup(yesterday, 5, 4, 3, 2, 1).get(0);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < PARALLEL_REQUESTS; i++) {
            calls.add(() -> claim(first.getId()).returnResult().getStatus().value());
        }

        List<Integer> statuses = runInParallel(calls);

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(PARALLEL_REQUESTS - 1);
        assertThat(coinsOf(first)).isEqualTo(START_COINS + 10_000);
    }

    @Test
    void aClaimRacingLevelUpsLosesNeitherTheRewardNorALevel() throws Exception {
        User first = startedGroup(yesterday, 5, 4, 3, 2, 1).get(0);
        List<Callable<Integer>> calls = new ArrayList<>();
        calls.add(() -> claim(first.getId()).returnResult().getStatus().value());
        for (int i = 0; i < PARALLEL_REQUESTS; i++) {
            calls.add(() -> restClient
                    .post()
                    .uri("/api/v1/users/{id}/level-ups", first.getId())
                    .exchange()
                    .returnResult()
                    .getStatus()
                    .value());
        }

        assertThat(runInParallel(calls)).containsOnly(200);

        User after = userRepository.findById(first.getId()).orElseThrow();
        assertThat(after.getLevel()).isEqualTo(20 + PARALLEL_REQUESTS);
        assertThat(after.getCoins()).isEqualTo(START_COINS + 10_000 + PARALLEL_REQUESTS * LEVEL_UP_COINS);
    }

    private long tournament(String date, String endsAt) {
        jdbcTemplate.update(
                "INSERT INTO tournaments (tournament_date, starts_at, ends_at) VALUES (?, ?, ?)",
                date,
                date + " 00:00:00",
                endsAt);
        return jdbcTemplate.queryForObject("SELECT id FROM tournaments WHERE tournament_date = ?", Long.class, date);
    }

    // members in Country order, each with the score given; started in the past
    private List<User> startedGroup(long tournamentId, int... scores) {
        return startedGroup(tournamentId, null, scores);
    }

    // as above, with an existing user as the first (Turkish) member
    private List<User> startedGroup(long tournamentId, User firstMember, int... scores) {
        List<User> members = new ArrayList<>();
        long groupId = 0;
        for (int i = 0; i < scores.length; i++) {
            User member = i == 0 && firstMember != null ? firstMember : newUser(Country.values()[i], START_COINS);
            groupId = matchmaker.join(tournamentId, member.getId(), member.getCountry());
            jdbcTemplate.update(
                    "UPDATE participations SET score = ?, last_scored_at = '2026-12-11 12:00:00'"
                            + " WHERE tournament_id = ? AND user_id = ?",
                    scores[i],
                    tournamentId,
                    member.getId());
            members.add(member);
        }
        jdbcTemplate.update("UPDATE tournament_groups SET started_at = '2026-12-11 08:00:00' WHERE id = ?", groupId);
        return members;
    }

    private String claimedAt(User user, long tournamentId) {
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(reward_claimed_at, '%Y-%m-%d %H:%i:%s.%f') FROM participations"
                        + " WHERE tournament_id = ? AND user_id = ?",
                String.class, tournamentId, user.getId());
    }

    private long coinsOf(User user) {
        return userRepository.findById(user.getId()).orElseThrow().getCoins();
    }

    private RestTestClient.ResponseSpec claim(long userId) {
        return restClient.post().uri("/api/v1/users/{id}/reward-claims", userId).exchange();
    }

    private UserProgressResponse claimOk(User user) {
        return claim(user.getId())
                .expectStatus()
                .isOk()
                .expectBody(UserProgressResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private void expectRejection(User user, String code) {
        claim(user.getId())
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo(code);
    }

    private static List<Integer> runInParallel(List<Callable<Integer>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> call : calls) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }
        return statuses;
    }

    private User newUser(Country country, long coins) {
        userSequence++;
        return userRepository.save(new User("claimer_" + userSequence, 20, coins, country));
    }
}
