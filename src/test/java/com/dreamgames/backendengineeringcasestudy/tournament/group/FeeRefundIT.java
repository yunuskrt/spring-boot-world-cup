package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.Concurrently;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import com.dreamgames.backendengineeringcasestudy.user.UserService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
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
class FeeRefundIT {

    private static final long FEE = 1_000;
    private static final long LEVEL_UP_COINS = 25;
    private static final long AFTER_FEE = 4_000;
    private static final int PARALLEL_LEVEL_UPS = 20;
    private static final String NOW = "2026-12-12 10:15:30.000000";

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
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private long yesterday;
    private int userSequence;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        yesterday = tournament("2026-12-11", "2026-12-11 20:00:00");
    }

    @Test
    void aLevelUpRefundsAnUnstartedGroupsFeeOnce() {
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);

        UserProgressResponse first = levelUp(user);

        assertThat(first.coins()).isEqualTo(AFTER_FEE + FEE + LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isEqualTo(NOW);
        assertThat(levelUp(user).coins()).isEqualTo(AFTER_FEE + FEE + 2 * LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isEqualTo(NOW);
    }

    @Test
    void anEntryRefundsYesterdaysFeeFirstSoTheRefundCanPayForIt() {
        User user = newUser(20, 500);
        long participation = enterUnstarted(yesterday, user);

        enter(user).expectStatus().isCreated();

        assertThat(coinsOf(user)).isEqualTo(500);
        assertThat(refundedAt(participation)).isEqualTo(NOW);
        assertThat(participationIn(todaysTournament(), user)).isEqualTo(1);
    }

    @Test
    void aStartedGroupIsNotRefunded() {
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);
        jdbcTemplate.update(
                "UPDATE tournament_groups SET started_at = '2026-12-11 08:00:00'"
                        + " WHERE id = (SELECT group_id FROM participations WHERE id = ?)",
                participation);

        assertThat(levelUp(user).coins()).isEqualTo(AFTER_FEE + LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isNull();
    }

    @Test
    void aTournamentWhoseResultsAreNotFinalIsNotRefundedYet() {
        long justEnded = tournament("2026-12-10", "2026-12-12 10:15:00");
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(justEnded, user);

        assertThat(levelUp(user).coins()).isEqualTo(AFTER_FEE + LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isNull();
    }

    @Test
    void aUserWhoNeverEnteredGetsNoRefund() {
        User user = newUser(20, AFTER_FEE);

        assertThat(levelUp(user).coins()).isEqualTo(AFTER_FEE + LEVEL_UP_COINS);
    }

    @Test
    void aLevelUpRolledBackAfterTheRefundRollsTheRefundBack() {
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(userService.levelUp(user.getId()).coins()).isEqualTo(AFTER_FEE + FEE + LEVEL_UP_COINS);
            status.setRollbackOnly();
        });

        assertThat(coinsOf(user)).isEqualTo(AFTER_FEE);
        assertThat(refundedAt(participation)).isNull();
    }

    @Test
    void aRejectedEntryRollsTheRefundBack() {
        User user = newUser(19, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);

        enter(user)
                .expectStatus()
                .isEqualTo(422)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("LEVEL_TOO_LOW");

        assertThat(coinsOf(user)).isEqualTo(AFTER_FEE);
        assertThat(refundedAt(participation)).isNull();
    }

    @Test
    void parallelLevelUpsRefundExactlyOnce() throws Exception {
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < PARALLEL_LEVEL_UPS; i++) {
            calls.add(() -> levelUpStatus(user));
        }

        assertThat(Concurrently.run(calls)).containsOnly(200);

        User after = userRepository.findById(user.getId()).orElseThrow();
        assertThat(after.getLevel()).isEqualTo(20 + PARALLEL_LEVEL_UPS);
        assertThat(after.getCoins()).isEqualTo(AFTER_FEE + FEE + PARALLEL_LEVEL_UPS * LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isEqualTo(NOW);
    }

    @Test
    void aParallelEntryAndLevelUpsRefundOnceAndChargeOnce() throws Exception {
        User user = newUser(20, AFTER_FEE);
        long participation = enterUnstarted(yesterday, user);
        List<Callable<Integer>> calls = new ArrayList<>();
        calls.add(() -> enter(user).returnResult().getStatus().value());
        for (int i = 0; i < PARALLEL_LEVEL_UPS; i++) {
            calls.add(() -> levelUpStatus(user));
        }

        List<Integer> statuses = Concurrently.run(calls);

        assertThat(statuses.get(0)).isEqualTo(201);
        assertThat(statuses.subList(1, statuses.size())).containsOnly(200);
        User after = userRepository.findById(user.getId()).orElseThrow();
        assertThat(after.getLevel()).isEqualTo(20 + PARALLEL_LEVEL_UPS);
        assertThat(after.getCoins()).isEqualTo(AFTER_FEE + FEE - FEE + PARALLEL_LEVEL_UPS * LEVEL_UP_COINS);
        assertThat(refundedAt(participation)).isEqualTo(NOW);
        assertThat(participationIn(todaysTournament(), user)).isEqualTo(1);
    }

    private long tournament(String date, String endsAt) {
        jdbcTemplate.update(
                "INSERT INTO tournaments (tournament_date, starts_at, ends_at) VALUES (?, ?, ?)",
                date,
                date + " 00:00:00",
                endsAt);
        return jdbcTemplate.queryForObject("SELECT id FROM tournaments WHERE tournament_date = ?", Long.class, date);
    }

    private long todaysTournament() {
        return tournamentService.currentTournament().orElseThrow().id();
    }

    private long enterUnstarted(long tournamentId, User user) {
        matchmaker.join(tournamentId, user.getId(), user.getCountry());
        return jdbcTemplate.queryForObject(
                "SELECT id FROM participations WHERE tournament_id = ? AND user_id = ?",
                Long.class,
                tournamentId,
                user.getId());
    }

    private String refundedAt(long participationId) {
        return jdbcTemplate.queryForObject(
                "SELECT DATE_FORMAT(refunded_at, '%Y-%m-%d %H:%i:%s.%f') FROM participations WHERE id = ?",
                String.class, participationId);
    }

    private int participationIn(long tournamentId, User user) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM participations WHERE tournament_id = ? AND user_id = ?",
                Integer.class,
                tournamentId,
                user.getId());
    }

    private long coinsOf(User user) {
        return userRepository.findById(user.getId()).orElseThrow().getCoins();
    }

    private UserProgressResponse levelUp(User user) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/level-ups", user.getId())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(UserProgressResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private int levelUpStatus(User user) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/level-ups", user.getId())
                .exchange()
                .returnResult()
                .getStatus()
                .value();
    }

    private RestTestClient.ResponseSpec enter(User user) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/tournament-entries", user.getId())
                .exchange();
    }

    private User newUser(int level, long coins) {
        userSequence++;
        return userRepository.save(new User("refunded_" + userSequence, level, coins, Country.FRANCE));
    }
}
