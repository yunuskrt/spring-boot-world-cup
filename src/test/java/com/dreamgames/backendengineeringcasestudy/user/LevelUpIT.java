package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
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
import org.springframework.test.web.servlet.client.RestTestClient;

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

    private RestTestClient.ResponseSpec levelUp(long id) {
        return restClient.post().uri("/api/v1/users/{id}/level-ups", id).exchange();
    }
}
