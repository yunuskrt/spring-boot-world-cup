package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class UnclaimedRewardIT {

    private static final long TIMEOUT_SECONDS = 30;
    private static final long START_COINS = 5_000;
    private static final long FEE = EntryEligibility.ENTRY_FEE;
    private static final int RACE_ROUNDS = 10;
    private static final long CLAIM_LATE_MILLIS = 25;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long yesterday;
    private long today;
    private int userSequence;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        today = tournamentService.currentTournament().orElseThrow().id();
        jdbcTemplate.update("INSERT INTO tournaments (tournament_date, starts_at, ends_at)"
                + " VALUES ('2026-12-11', '2026-12-11 00:00:00', '2026-12-11 20:00:00')");
        yesterday = jdbcTemplate.queryForObject(
                "SELECT id FROM tournaments WHERE tournament_date = '2026-12-11'", Long.class);
    }

    @Test
    void firstPlaceMustClaimBeforeEnteringAgain() {
        User first = startedGroup().get(0);

        expectEntryRejected(first, "UNCLAIMED_REWARD");
        assertThat(coinsOf(first)).isEqualTo(START_COINS);
        assertThat(entriesToday(first)).isZero();

        claim(first).expectStatus().isOk();
        enter(first).expectStatus().isCreated();
        assertThat(coinsOf(first)).isEqualTo(START_COINS + 10_000 - FEE);
    }

    @Test
    void fourthPlaceMustClaimTooThoughItWinsNothing() {
        User fourth = startedGroup().get(3);

        expectEntryRejected(fourth, "UNCLAIMED_REWARD");

        claim(fourth).expectStatus().isOk();
        assertThat(coinsOf(fourth)).isEqualTo(START_COINS);
        enter(fourth).expectStatus().isCreated();
        assertThat(coinsOf(fourth)).isEqualTo(START_COINS - FEE);
    }

    @Test
    void aGroupThatNeverFilledIsRefundedAndDoesNotBlock() {
        User user = newUser(Country.FRANCE, START_COINS - FEE);
        matchmaker.join(yesterday, user.getId(), user.getCountry());

        enter(user).expectStatus().isCreated();

        assertThat(coinsOf(user)).isEqualTo(START_COINS - FEE);
        assertThat(entriesToday(user)).isEqualTo(1);
    }

    @Test
    void aClaimedResultDoesNotBlock() {
        User second = startedGroup().get(1);
        claim(second).expectStatus().isOk();

        enter(second).expectStatus().isCreated();

        assertThat(coinsOf(second)).isEqualTo(START_COINS + 5_000 - FEE);
    }

    @Test
    void anEntryRacingAClaimNeverSkipsTheUnclaimedResult() throws Exception {
        for (int round = 0; round < RACE_ROUNDS; round++) {
            User first = startedGroup().get(0);

            // odd rounds hold the claim back so the entry can lock first
            long claimDelay = round % 2 == 0 ? 0 : CLAIM_LATE_MILLIS;
            String[] outcomes = claimAndEnterTogether(first, claimDelay);

            assertThat(outcomes[0]).isEqualTo("200");
            assertThat(claimedYesterday(first)).isTrue();
            if (outcomes[1].startsWith("201")) {
                assertThat(coinsOf(first)).isEqualTo(START_COINS + 10_000 - FEE);
                assertThat(entriesToday(first)).isEqualTo(1);
            } else {
                assertThat(outcomes[1]).startsWith("409").contains("\"code\":\"UNCLAIMED_REWARD\"");
                assertThat(coinsOf(first)).isEqualTo(START_COINS + 10_000);
                assertThat(entriesToday(first)).isZero();
            }
        }
    }

    // five new users, one per country, ranked in Country order; started
    private List<User> startedGroup() {
        List<User> members = new ArrayList<>();
        long groupId = 0;
        for (int i = 0; i < Country.values().length; i++) {
            User member = newUser(Country.values()[i], START_COINS);
            groupId = matchmaker.join(yesterday, member.getId(), member.getCountry());
            jdbcTemplate.update(
                    "UPDATE participations SET score = ?, last_scored_at = '2026-12-11 12:00:00'"
                            + " WHERE tournament_id = ? AND user_id = ?",
                    Country.values().length - i,
                    yesterday,
                    member.getId());
            members.add(member);
        }
        jdbcTemplate.update("UPDATE tournament_groups SET started_at = '2026-12-11 08:00:00' WHERE id = ?", groupId);
        return members;
    }

    // the claim's status, and the entry's status followed by its body
    private String[] claimAndEnterTogether(User user, long claimDelayMillis) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<String> claim = executor.submit(() -> {
                start.await();
                Thread.sleep(claimDelayMillis);
                return String.valueOf(claim(user).returnResult().getStatus().value());
            });
            Future<String> entry = executor.submit(() -> {
                start.await();
                EntityExchangeResult<String> result =
                        enter(user).expectBody(String.class).returnResult();
                return result.getStatus().value() + " " + result.getResponseBody();
            });
            start.countDown();
            return new String[] {
                claim.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), entry.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            };
        } finally {
            executor.shutdownNow();
        }
    }

    private RestTestClient.ResponseSpec enter(User user) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/tournament-entries", user.getId())
                .exchange();
    }

    private RestTestClient.ResponseSpec claim(User user) {
        return restClient
                .post()
                .uri("/api/v1/users/{id}/reward-claims", user.getId())
                .exchange();
    }

    private void expectEntryRejected(User user, String code) {
        enter(user)
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo(code);
    }

    private long coinsOf(User user) {
        return userRepository.findById(user.getId()).orElseThrow().getCoins();
    }

    private int entriesToday(User user) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM participations WHERE tournament_id = ? AND user_id = ?",
                Integer.class,
                today,
                user.getId());
    }

    private boolean claimedYesterday(User user) {
        return jdbcTemplate.queryForObject(
                "SELECT reward_claimed_at IS NOT NULL FROM participations WHERE tournament_id = ? AND user_id = ?",
                Boolean.class,
                yesterday,
                user.getId());
    }

    private User newUser(Country country, long coins) {
        userSequence++;
        return userRepository.save(new User("reentry_" + userSequence, 20, coins, country));
    }
}
