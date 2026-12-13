package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.config.TournamentProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FeeRefunderTest {

    private static final long USER_ID = 42L;
    private static final long PARTICIPATION_ID = 9L;
    private static final long FEE = 1_000;
    private static final Instant NOW = Instant.parse("2026-12-13T10:15:30Z");
    private static final Instant FINAL_BEFORE = Instant.parse("2026-12-13T10:14:30Z");

    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final FeeRefunder refunder = new FeeRefunder(
            participationRepository, new TournamentProperties(Duration.ofMinutes(1)), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aUserWhoNeverEnteredGetsNothingAndNoUpdateRuns() {
        when(participationRepository.findLatestParticipationId(USER_ID)).thenReturn(Optional.empty());

        assertThat(refunder.refundPending(USER_ID)).isZero();
        verify(participationRepository, never()).refund(anyLong(), anyLong(), any(), any());
    }

    @Test
    void refundsTheNewestEntryOnlyIfItsResultsWereFinalOneGracePeriodAgo() {
        when(participationRepository.findLatestParticipationId(USER_ID)).thenReturn(Optional.of(PARTICIPATION_ID));
        // MySQL reports two changed rows: the participation and the user
        when(participationRepository.refund(PARTICIPATION_ID, FEE, NOW, FINAL_BEFORE))
                .thenReturn(2);

        assertThat(refunder.refundPending(USER_ID)).isEqualTo(FEE);
    }

    @Test
    void anEntryThatIsNotDueReturnsNothing() {
        when(participationRepository.findLatestParticipationId(USER_ID)).thenReturn(Optional.of(PARTICIPATION_ID));
        when(participationRepository.refund(PARTICIPATION_ID, FEE, NOW, FINAL_BEFORE))
                .thenReturn(0);

        assertThat(refunder.refundPending(USER_ID)).isZero();
    }
}
