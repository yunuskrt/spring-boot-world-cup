package com.dreamgames.backendengineeringcasestudy.common;

import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GlobalExceptionHandlerIT {

    @Autowired
    private RestTestClient restClient;

    @Test
    void returnsErrorShapeForUnknownPathOverHttp() {
        restClient
                .get()
                .uri("/api/v1/does-not-exist")
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("NOT_FOUND")
                .jsonPath("$.path")
                .isEqualTo("/api/v1/does-not-exist")
                .jsonPath("$.timestamp")
                .isNotEmpty()
                .jsonPath("$.fieldErrors")
                .isEmpty();
    }

    @Test
    void returnsErrorShapeForWrongMethodOnStatus() {
        restClient
                .post()
                .uri("/status")
                .exchange()
                .expectStatus()
                .isEqualTo(405)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("METHOD_NOT_ALLOWED");
    }
}
