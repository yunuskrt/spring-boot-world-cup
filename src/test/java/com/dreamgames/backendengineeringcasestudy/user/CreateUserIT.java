package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.Concurrently;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, DatabaseCleaner.class})
class CreateUserIT {

    private static final int PARALLEL_REQUESTS = 20;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void clearUsers() {
        databaseCleaner.clean();
    }

    @Test
    void createsUserAndStoresIt() {
        UserProgressResponse response = create("{\"username\":\"Player_One\"}")
                .expectStatus()
                .isCreated()
                .expectBody(UserProgressResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(response).isNotNull();
        assertThat(response.id()).isPositive();
        assertThat(response.username()).isEqualTo("Player_One");
        assertThat(response.level()).isEqualTo(1);
        assertThat(response.coins()).isEqualTo(5_000);
        assertThat(response.country()).isNotNull();
        assertThat(UserProgressResponse.from(
                        userRepository.findById(response.id()).orElseThrow()))
                .isEqualTo(response);
    }

    @Test
    void ignoresClientSuppliedProgressFields() {
        create("{\"username\":\"cheater\",\"coins\":99999,\"level\":50,\"country\":\"TURKEY\",\"id\":999}")
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.coins")
                .isEqualTo(5_000)
                .jsonPath("$.level")
                .isEqualTo(1)
                .jsonPath("$.id")
                .value(id -> assertThat(((Number) id).longValue()).isNotEqualTo(999));
    }

    @Test
    void rejectsDuplicateUsername() {
        create("{\"username\":\"player_1\"}").expectStatus().isCreated();

        create("{\"username\":\"player_1\"}")
                .expectStatus()
                .isEqualTo(HttpStatus.CONFLICT)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("USERNAME_TAKEN");
    }

    @Test
    void rejectsUsernameThatDiffersOnlyInCase() {
        create("{\"username\":\"player_1\"}").expectStatus().isCreated();

        create("{\"username\":\"Player_1\"}")
                .expectStatus()
                .isEqualTo(HttpStatus.CONFLICT)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("USERNAME_TAKEN");
    }

    @Test
    void parallelRequestsForOneUsernameCreateExactlyOneUser() throws Exception {
        List<Integer> statuses = Concurrently.repeat(
                PARALLEL_REQUESTS,
                () -> create("{\"username\":\"racer\"}")
                        .returnResult()
                        .getStatus()
                        .value());

        assertThat(statuses)
                .filteredOn(status -> status == HttpStatus.CREATED.value())
                .hasSize(1);
        assertThat(statuses)
                .filteredOn(status -> status == HttpStatus.CONFLICT.value())
                .hasSize(PARALLEL_REQUESTS - 1);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    private RestTestClient.ResponseSpec create(String body) {
        return restClient
                .post()
                .uri("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }
}
