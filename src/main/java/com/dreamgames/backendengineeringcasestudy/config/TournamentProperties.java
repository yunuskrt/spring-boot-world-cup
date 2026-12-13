package com.dreamgames.backendengineeringcasestudy.config;

import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("worldcup.tournament")
public record TournamentProperties(
        @NotNull @DefaultValue("PT1M") Duration resultsGrace) {

    @AssertTrue(message = "must be longer than the write transaction timeout") public boolean isResultsGraceLongerThanWriteTimeout() {
        return resultsGrace == null
                || resultsGrace.compareTo(Duration.ofSeconds(TransactionTimeouts.WRITE_SECONDS)) > 0;
    }
}
