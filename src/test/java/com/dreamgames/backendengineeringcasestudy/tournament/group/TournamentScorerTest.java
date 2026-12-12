package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TournamentScorerTest {

    private static final long USER_ID = 42L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final int MEMBER_LEVEL = 21;
    private static final Instant OPEN = Instant.parse("2026-12-12T10:15:30Z");

    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-12T00:00:00Z", "2026-12-12T10:15:30Z", "2026-12-12T19:59:59.999Z"})
    void addsAPointForTodayWhileTheWindowIsOpen(String instant) {
        Instant now = Instant.parse(instant);

        scorerAt(now).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verify(participationRepository).addPoint(USER_ID, TODAY, now);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-12T20:00:00Z", "2026-12-12T23:30:00Z"})
    void touchesNothingFromTwentyUtc(String instant) {
        scorerAt(Instant.parse(instant)).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verifyNoInteractions(participationRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 19, 20})
    void touchesNothingWhileTheLevelIsTooLowToHaveEntered(int newLevel) {
        scorerAt(OPEN).recordLevelUp(USER_ID, newLevel);

        verifyNoInteractions(participationRepository);
    }

    @Test
    void scoresTheFirstLevelAboveTheEntryMinimum() {
        scorerAt(OPEN).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verify(participationRepository).addPoint(USER_ID, TODAY, OPEN);
    }

    private TournamentScorer scorerAt(Instant now) {
        return new TournamentScorer(participationRepository, Clock.fixed(now, ZoneOffset.UTC));
    }
}
