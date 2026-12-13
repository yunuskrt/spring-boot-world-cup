package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardEntry;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardResponse;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Duration;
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
class EnterTournamentIT {

    private static final long TIMEOUT_SECONDS = 30;
    private static final long STARTING_COINS = 5_000;
    private static final long AFTER_FEE = STARTING_COINS - EntryEligibility.ENTRY_FEE;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private long tournamentId;
    private int userSequence;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        tournamentId = tournamentService.currentTournament().orElseThrow().id();
    }

    @Test
    void eligibleUserEntersPaysTheFeeAndSeesTheirWaitingGroup() {
        User user = newUser(Country.FRANCE, 20, STARTING_COINS);

        GroupLeaderboardResponse response = enterExpectingCreated(user);

        assertThat(response.tournamentId()).isEqualTo(tournamentId);
        assertThat(response.startedAt()).isNull();
        assertThat(response.entries())
                .containsExactly(new GroupLeaderboardEntry(user.getId(), user.getUsername(), Country.FRANCE, 0));
        assertThat(coinsOf(user)).isEqualTo(AFTER_FEE);
        assertThat(participationsOf(user)).isEqualTo(1);
    }

    @Test
    void secondEntryIsRejectedAndChargesNothing() {
        User user = newUser(Country.GERMANY, 20, STARTING_COINS);
        enterExpectingCreated(user);

        expectRejection(user, 409, "ALREADY_ENTERED");

        assertThat(coinsOf(user)).isEqualTo(AFTER_FEE);
        assertThat(participationsOf(user)).isEqualTo(1);
    }

    @Test
    void userBelowLevelTwentyIsRejectedAndChargedNothing() {
        User user = newUser(Country.TURKEY, 19, STARTING_COINS);

        expectRejection(user, 422, "LEVEL_TOO_LOW");

        assertThat(coinsOf(user)).isEqualTo(STARTING_COINS);
        assertThat(participationsOf(user)).isZero();
    }

    @Test
    void userWithoutTheFeeIsRejectedAndChargedNothing() {
        User user = newUser(Country.TURKEY, 20, EntryEligibility.ENTRY_FEE - 1);

        expectRejection(user, 422, "INSUFFICIENT_COINS");

        assertThat(coinsOf(user)).isEqualTo(EntryEligibility.ENTRY_FEE - 1);
        assertThat(participationsOf(user)).isZero();
    }

    @Test
    void unknownUserGetsNotFound() {
        restClient
                .post()
                .uri("/api/v1/users/{id}/tournament-entries", Long.MAX_VALUE)
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("USER_NOT_FOUND");
    }

    @Test
    void fiveCountriesShareAGroupThatStartsWithTheFifthEntry() {
        List<User> users = new ArrayList<>();
        List<GroupLeaderboardResponse> responses = new ArrayList<>();
        for (Country country : Country.values()) {
            User user = newUser(country, 20, STARTING_COINS);
            users.add(user);
            responses.add(enterExpectingCreated(user));
        }

        assertThat(responses)
                .extracting(GroupLeaderboardResponse::groupId)
                .containsOnly(responses.get(0).groupId());
        assertThat(responses.get(3).startedAt()).isNull();
        GroupLeaderboardResponse fifth = responses.get(4);
        assertThat(fifth.startedAt()).isEqualTo(FixedClockConfiguration.NOW);
        assertThat(fifth.entries()).hasSize(5);
        // equal scores fall back to join order until Phase 09's tie rule
        assertThat(fifth.entries())
                .extracting(GroupLeaderboardEntry::userId)
                .containsExactlyElementsOf(users.stream().map(User::getId).toList());
    }

    @Test
    void parallelEntriesByOneUserChargeTheFeeOnce() throws Exception {
        User user = newUser(Country.FRANCE, 20, STARTING_COINS);
        List<User> sameUserTenTimes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            sameUserTenTimes.add(user);
        }

        List<Integer> statuses = enterInParallel(sameUserTenTimes);

        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(9);
        assertThat(coinsOf(user)).isEqualTo(AFTER_FEE);
        assertThat(participationsOf(user)).isEqualTo(1);
    }

    @Test
    void parallelEntriesTenPerCountryFillTenStartedGroups() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            for (Country country : Country.values()) {
                users.add(newUser(country, 20, STARTING_COINS));
            }
        }

        List<Integer> statuses = enterInParallel(users);

        assertThat(statuses).containsOnly(201).hasSize(50);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM tournament_groups" + " WHERE member_count = 5 AND started_at IS NOT NULL",
                        Integer.class))
                .isEqualTo(10);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tournament_groups", Integer.class))
                .isEqualTo(10);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE coins = ?", Integer.class, AFTER_FEE))
                .isEqualTo(50);
    }

    @Test
    void anEntryBlockedPastTheWriteTimeoutFailsAndTakesNoFee() throws Exception {
        User user = newUser(Country.GERMANY, 20, STARTING_COINS);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder =
                    executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        jdbcTemplate.queryForObject(
                                "SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, user.getId());
                        locked.countDown();
                        awaitQuietly(release);
                    }));
            assertThat(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

            long started = System.nanoTime();
            enter(user.getId()).expectStatus().is5xxServerError();
            Duration waited = Duration.ofNanos(System.nanoTime() - started);

            release.countDown();
            holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            // MySQL alone would wait 50 s for the row lock
            assertThat(waited)
                    .isBetween(
                            Duration.ofSeconds(TransactionTimeouts.WRITE_SECONDS - 1),
                            Duration.ofSeconds(TransactionTimeouts.WRITE_SECONDS + 5));
        } finally {
            release.countDown();
            executor.shutdownNow();
        }

        assertThat(coinsOf(user)).isEqualTo(STARTING_COINS);
        assertThat(participationsOf(user)).isZero();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private GroupLeaderboardResponse enterExpectingCreated(User user) {
        return enter(user.getId())
                .expectStatus()
                .isCreated()
                .expectBody(GroupLeaderboardResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private void expectRejection(User user, int status, String code) {
        enter(user.getId())
                .expectStatus()
                .isEqualTo(status)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo(code);
    }

    private List<Integer> enterInParallel(List<User> users) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(users.size());
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (User user : users) {
                Callable<Integer> call = () -> {
                    start.await();
                    return enter(user.getId()).returnResult().getStatus().value();
                };
                futures.add(executor.submit(call));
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

    private RestTestClient.ResponseSpec enter(long userId) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/tournament-entries", userId)
                .exchange();
    }

    private long coinsOf(User user) {
        return userRepository.findById(user.getId()).orElseThrow().getCoins();
    }

    private int participationsOf(User user) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM participations WHERE user_id = ?", Integer.class, user.getId());
    }

    private User newUser(Country country, int level, long coins) {
        userSequence++;
        return userRepository.save(new User("entrant_" + userSequence, level, coins, country));
    }
}
