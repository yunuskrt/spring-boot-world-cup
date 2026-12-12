package com.dreamgames.backendengineeringcasestudy.tournament;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.test.util.ReflectionTestUtils;

class TournamentServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final long TOURNAMENT_ID = 7L;

    private final TournamentRepository tournamentRepository = mock(TournamentRepository.class);

    @Test
    void returnsNothingAndTouchesNoTableOutsideTheWindow() {
        assertThat(serviceAt("2026-12-12T21:30:00Z").currentTournament()).isEmpty();
        verifyNoInteractions(tournamentRepository);
    }

    @Test
    void returnsNothingAtExactlyTwentyUtc() {
        assertThat(serviceAt("2026-12-12T20:00:00Z").currentTournament()).isEmpty();
        verifyNoInteractions(tournamentRepository);
    }

    @Test
    void returnsTheExistingRowWithoutInserting() {
        when(tournamentRepository.findByDate(TODAY)).thenReturn(Optional.of(storedTournament()));

        Optional<TournamentInfo> current = serviceAt("2026-12-12T10:15:30Z").currentTournament();

        assertThat(current).contains(expectedInfo());
        verify(tournamentRepository, never()).insertIfAbsent(any(), any(), any());
    }

    @Test
    void returnsTodaysRowAtExactlyMidnight() {
        when(tournamentRepository.findByDate(TODAY)).thenReturn(Optional.of(storedTournament()));

        assertThat(serviceAt("2026-12-12T00:00:00Z").currentTournament()).contains(expectedInfo());
    }

    @Test
    void insertsAMissingRowWithTheDaysWindowThenReadsItBack() {
        when(tournamentRepository.findByDate(TODAY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(storedTournament()));

        Optional<TournamentInfo> current = serviceAt("2026-12-12T10:15:30Z").currentTournament();

        assertThat(current).contains(expectedInfo());
        InOrder order = inOrder(tournamentRepository);
        order.verify(tournamentRepository).findByDate(TODAY);
        order.verify(tournamentRepository)
                .insertIfAbsent(TODAY, Instant.parse("2026-12-12T00:00:00Z"), Instant.parse("2026-12-12T20:00:00Z"));
        order.verify(tournamentRepository).findByDate(TODAY);
    }

    @Test
    void readsTheWinnersRowWhenTheInsertLosesADeadlock() {
        when(tournamentRepository.findByDate(TODAY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(storedTournament()));
        when(tournamentRepository.insertIfAbsent(any(), any(), any()))
                .thenThrow(new CannotAcquireLockException("Deadlock found when trying to get lock"));

        assertThat(serviceAt("2026-12-12T10:15:30Z").currentTournament()).contains(expectedInfo());
    }

    @Test
    void failsWhenTheRowIsStillMissingAfterTheInsert() {
        when(tournamentRepository.findByDate(TODAY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt("2026-12-12T10:15:30Z").currentTournament())
                .isInstanceOf(IllegalStateException.class);
    }

    private TournamentService serviceAt(String instant) {
        return new TournamentService(tournamentRepository, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private static Tournament storedTournament() {
        Tournament tournament = Tournament.forDate(TODAY);
        ReflectionTestUtils.setField(tournament, "id", TOURNAMENT_ID);
        return tournament;
    }

    private static TournamentInfo expectedInfo() {
        return new TournamentInfo(
                TOURNAMENT_ID, TODAY, Instant.parse("2026-12-12T00:00:00Z"), Instant.parse("2026-12-12T20:00:00Z"));
    }
}
