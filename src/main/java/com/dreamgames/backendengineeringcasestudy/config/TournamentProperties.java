package com.dreamgames.backendengineeringcasestudy.config;

import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentSchedule;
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

    // refunds look only at the newest entry: results must be final before the next entry
    @AssertTrue(message = "must end before the next tournament opens") public boolean isResultsGraceWithinOvernightBreak() {
        Duration overnightBreak =
                Duration.ofDays(1).minus(Duration.between(TournamentSchedule.START, TournamentSchedule.END));
        return resultsGrace == null || resultsGrace.compareTo(overnightBreak) <= 0;
    }
}
