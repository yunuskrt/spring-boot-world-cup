package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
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
@Import({TestcontainersConfiguration.class, DatabaseCleaner.class})
class LevelUpIT {

    private static final int PARALLEL_REQUESTS = 50;
    private static final long TIMEOUT_SECONDS = 30;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private long userId;

    @BeforeEach
    void createUser() {
        databaseCleaner.clean();
        userId = userRepository.save(User.newPlayer("leveller", Country.TURKEY)).getId();
    }

    @Test
    void levelUpAddsOneLevelAndTwentyFiveCoins() {
        UserProgressResponse response = levelUp(userId)
                .expectStatus()
                .isOk()
                .expectBody(UserProgressResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isEqualTo(new UserProgressResponse(userId, "leveller", 2, 5_025, Country.TURKEY));
        assertThat(UserProgressResponse.from(userRepository.findById(userId).orElseThrow()))
                .isEqualTo(response);
    }

    @Test
    void levelUpOfUnknownUserReturnsNotFoundAndChangesNothing() {
        levelUp(userId + 1_000)
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("USER_NOT_FOUND");

        User unchanged = userRepository.findById(userId).orElseThrow();
        assertThat(unchanged.getLevel()).isEqualTo(1);
        assertThat(unchanged.getCoins()).isEqualTo(5_000);
    }

    @Test
    void parallelLevelUpsLoseNoUpdate() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> request = () -> {
            start.await();
            UserProgressResponse response = levelUp(userId)
                    .expectStatus()
                    .isOk()
                    .expectBody(UserProgressResponse.class)
                    .returnResult()
                    .getResponseBody();
            return response.level();
        };
        ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS);
        List<Integer> levels = new ArrayList<>();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < PARALLEL_REQUESTS; i++) {
                futures.add(executor.submit(request));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                levels.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        User user = userRepository.findById(userId).orElseThrow();
        assertThat(user.getLevel()).isEqualTo(1 + PARALLEL_REQUESTS);
        assertThat(user.getCoins()).isEqualTo(5_000 + 25L * PARALLEL_REQUESTS);
        assertThat(levels)
                .containsExactlyInAnyOrderElementsOf(
                        IntStream.rangeClosed(2, 1 + PARALLEL_REQUESTS).boxed().toList());
    }

    @Test
    void aLevelUpBlockedPastTheWriteTimeoutFailsAndChangesNothing() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder =
                    executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
                        locked.countDown();
                        awaitQuietly(release);
                    }));
            assertThat(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

            long started = System.nanoTime();
            levelUp(userId).expectStatus().is5xxServerError();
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

        User unchanged = userRepository.findById(userId).orElseThrow();
        assertThat(unchanged.getLevel()).isEqualTo(1);
        assertThat(unchanged.getCoins()).isEqualTo(5_000);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private RestTestClient.ResponseSpec levelUp(long id) {
        return restClient.post().uri("/api/v1/users/{id}/level-ups", id).exchange();
    }
}
