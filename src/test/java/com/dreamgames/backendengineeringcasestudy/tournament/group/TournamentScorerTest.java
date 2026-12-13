package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.leaderboard.country.CountryScoreRepository;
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
    private static final int SHARD = 10;
    private static final Instant OPEN = Instant.parse("2026-12-12T10:15:30Z");

    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final CountryScoreRepository countryScoreRepository = mock(CountryScoreRepository.class);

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

        verifyNoInteractions(participationRepository, countryScoreRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 19, 20})
    void touchesNothingWhileTheLevelIsTooLowToHaveEntered(int newLevel) {
        scorerAt(OPEN).recordLevelUp(USER_ID, newLevel);

        verifyNoInteractions(participationRepository, countryScoreRepository);
    }

    @Test
    void scoresTheFirstLevelAboveTheEntryMinimum() {
        scorerAt(OPEN).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verify(participationRepository).addPoint(USER_ID, TODAY, OPEN);
    }

    @Test
    void aCountedPointAlsoGoesToTheUsersCountryShard() {
        when(participationRepository.addPoint(USER_ID, TODAY, OPEN)).thenReturn(1);
        when(countryScoreRepository.addPoint(USER_ID, TODAY, SHARD)).thenReturn(2);

        scorerAt(OPEN).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verify(countryScoreRepository).addPoint(USER_ID, TODAY, SHARD);
    }

    @Test
    void aPointThatIsNotCountedNeverReachesTheCountryTotal() {
        when(participationRepository.addPoint(USER_ID, TODAY, OPEN)).thenReturn(0);

        scorerAt(OPEN).recordLevelUp(USER_ID, MEMBER_LEVEL);

        verifyNoInteractions(countryScoreRepository);
    }

    @Test
    void failsWhenTheCountryTotalMissesACountedPoint() {
        when(participationRepository.addPoint(USER_ID, TODAY, OPEN)).thenReturn(1);
        when(countryScoreRepository.addPoint(USER_ID, TODAY, SHARD)).thenReturn(0);

        TournamentScorer scorer = scorerAt(OPEN);

        assertThatThrownBy(() -> scorer.recordLevelUp(USER_ID, MEMBER_LEVEL)).isInstanceOf(IllegalStateException.class);
    }

    private TournamentScorer scorerAt(Instant now) {
        return new TournamentScorer(participationRepository, countryScoreRepository, Clock.fixed(now, ZoneOffset.UTC));
    }
}
