package com.dreamgames.backendengineeringcasestudy.tournament;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TournamentScheduleTest {

    @ParameterizedTest
    @CsvSource({
        "2026-12-12T00:00:00Z, true",
        "2026-12-12T10:15:30Z, true",
        "2026-12-12T19:59:59.999999999Z, true",
        "2026-12-12T20:00:00Z, false",
        "2026-12-12T20:00:00.000000001Z, false",
        "2026-12-12T23:59:59.999999999Z, false",
        "2026-12-11T23:59:59.999999999Z, false"
    })
    void isOpenFromMidnightUntilJustBeforeTwentyUtc(String instant, boolean open) {
        assertThat(TournamentSchedule.isOpen(Instant.parse(instant))).isEqualTo(open);
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-11T23:59:59.999999999Z, 2026-12-11",
        "2026-12-12T00:00:00Z, 2026-12-12",
        "2026-12-31T23:59:59Z, 2026-12-31",
        "2027-01-01T00:00:00Z, 2027-01-01"
    })
    void dateOfIsTheUtcDate(String instant, String date) {
        assertThat(TournamentSchedule.dateOf(Instant.parse(instant))).isEqualTo(LocalDate.parse(date));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-12, 2026-12-12T00:00:00Z, 2026-12-12T20:00:00Z",
        "2028-02-29, 2028-02-29T00:00:00Z, 2028-02-29T20:00:00Z",
        "2026-12-31, 2026-12-31T00:00:00Z, 2026-12-31T20:00:00Z"
    })
    void startAndEndAreMidnightAndTwentyUtc(String date, String start, String end) {
        LocalDate day = LocalDate.parse(date);

        assertThat(TournamentSchedule.startOf(day)).isEqualTo(Instant.parse(start));
        assertThat(TournamentSchedule.endOf(day)).isEqualTo(Instant.parse(end));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-12T19:59:59.999999999Z, false",
        "2026-12-12T20:00:00Z, false",
        "2026-12-12T20:00:59.999999999Z, false",
        "2026-12-12T20:01:00Z, true",
        "2026-12-13T09:00:00Z, true"
    })
    void resultsAreFinalFromTheEndPlusTheGrace(String now, boolean isFinal) {
        assertThat(TournamentSchedule.areResultsFinal(
                        Instant.parse(now), Instant.parse("2026-12-12T20:00:00Z"), Duration.ofMinutes(1)))
                .isEqualTo(isFinal);
    }
}
