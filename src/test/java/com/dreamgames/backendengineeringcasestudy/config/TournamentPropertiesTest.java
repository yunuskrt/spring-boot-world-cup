package com.dreamgames.backendengineeringcasestudy.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TournamentPropertiesTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "PT1S", "PT10S", "-PT1M"})
    void aGraceNoLongerThanTheWriteTimeoutIsRejected(String grace) {
        assertThat(violations(Duration.parse(grace)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("resultsGraceLongerThanWriteTimeout");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT10.001S", "PT11S", "PT1M", "PT4H"})
    void aGraceLongerThanTheWriteTimeoutIsAccepted(String grace) {
        assertThat(violations(Duration.parse(grace))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT4H0.000000001S", "PT5H", "P1D"})
    void aGraceRunningIntoTheNextTournamentIsRejected(String grace) {
        assertThat(violations(Duration.parse(grace)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("resultsGraceWithinOvernightBreak");
    }

    @Test
    void aMissingGraceIsRejected() {
        assertThat(violations(null))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("resultsGrace");
    }

    private static Set<ConstraintViolation<TournamentProperties>> violations(Duration grace) {
        return validator.validate(new TournamentProperties(grace));
    }
}
