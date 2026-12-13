package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentInfo;
import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.LastEntry;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class EntryRegistrarTest {

    private static final long USER_ID = 42L;
    private static final long TOURNAMENT_ID = 7L;
    private static final long GROUP_ID = 3L;
    private static final Instant NOW = Instant.parse("2026-12-12T10:15:30Z");
    private static final Instant YESTERDAY_ENDS_AT = Instant.parse("2026-12-11T20:00:00Z");
    private static final Instant STARTED_AT = Instant.parse("2026-12-11T08:00:00Z");
    private static final TournamentInfo TOURNAMENT = new TournamentInfo(
            TOURNAMENT_ID,
            LocalDate.of(2026, 12, 12),
            Instant.parse("2026-12-12T00:00:00Z"),
            Instant.parse("2026-12-12T20:00:00Z"));

    private final UserRepository userRepository = mock(UserRepository.class);
    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final Matchmaker matchmaker = mock(Matchmaker.class);
    private final FeeRefunder feeRefunder = mock(FeeRefunder.class);
    private final EntryRegistrar registrar = new EntryRegistrar(
            userRepository, participationRepository, matchmaker, feeRefunder, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void rejectsASecondEntryBeforeCheckingEligibility() {
        givenUser(19, 0);
        when(participationRepository.existsByTournamentIdAndUserId(TOURNAMENT_ID, USER_ID))
                .thenReturn(true);

        expectRejection(ErrorCode.ALREADY_ENTERED);
    }

    @Test
    void anEarlierEntryTodayIsReportedBeforeAnUnclaimedResult() {
        givenUser(20, 5_000);
        givenLastEntry(STARTED_AT, null);
        when(participationRepository.existsByTournamentIdAndUserId(TOURNAMENT_ID, USER_ID))
                .thenReturn(true);

        expectRejection(ErrorCode.ALREADY_ENTERED);
    }

    @Test
    void rejectsAnUnclaimedResultBeforeCheckingEligibility() {
        givenUser(19, 0);
        givenLastEntry(STARTED_AT, null);

        expectRejection(ErrorCode.UNCLAIMED_REWARD);
    }

    @Test
    void aClaimedResultDoesNotBlockTheEntry() {
        givenUser(20, 1_000);
        givenLastEntry(STARTED_AT, Instant.parse("2026-12-11T21:00:00Z"));
        givenEntrySucceeds();

        assertThat(registrar.register(USER_ID, TOURNAMENT)).isEqualTo(GROUP_ID);
    }

    @Test
    void aGroupThatNeverStartedDoesNotBlockTheEntry() {
        givenUser(20, 1_000);
        givenLastEntry(null, null);
        givenEntrySucceeds();

        assertThat(registrar.register(USER_ID, TOURNAMENT)).isEqualTo(GROUP_ID);
    }

    @Test
    void rejectsAUserBelowLevelTwenty() {
        givenUser(19, 5_000);

        expectRejection(ErrorCode.LEVEL_TOO_LOW);
    }

    @Test
    void rejectsAUserWithoutTheEntryFee() {
        givenUser(20, 999);

        expectRejection(ErrorCode.INSUFFICIENT_COINS);
    }

    @Test
    void locksTheUserThenChargesThenJoinsAndReturnsTheGroup() {
        givenUser(20, 1_000);
        when(userRepository.chargeFee(USER_ID, EntryEligibility.ENTRY_FEE)).thenReturn(1);
        when(matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE)).thenReturn(GROUP_ID);

        assertThat(registrar.register(USER_ID, TOURNAMENT)).isEqualTo(GROUP_ID);

        InOrder order = inOrder(userRepository, feeRefunder, participationRepository, matchmaker);
        order.verify(userRepository).findByIdForUpdate(USER_ID);
        order.verify(feeRefunder).refundPending(USER_ID, NOW);
        order.verify(participationRepository).existsByTournamentIdAndUserId(TOURNAMENT_ID, USER_ID);
        order.verify(participationRepository).findLastEntry(USER_ID);
        order.verify(userRepository).chargeFee(USER_ID, EntryEligibility.ENTRY_FEE);
        order.verify(matchmaker).join(TOURNAMENT_ID, USER_ID, Country.FRANCE);
    }

    @Test
    void aPendingRefundPaysForTheEntry() {
        givenUser(20, 500);
        when(feeRefunder.refundPending(USER_ID, NOW)).thenReturn(EntryEligibility.ENTRY_FEE);
        when(userRepository.chargeFee(USER_ID, EntryEligibility.ENTRY_FEE)).thenReturn(1);
        when(matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE)).thenReturn(GROUP_ID);

        assertThat(registrar.register(USER_ID, TOURNAMENT)).isEqualTo(GROUP_ID);
    }

    @Test
    void failsLoudlyWithoutJoiningWhenTheFeeIsNotCharged() {
        givenUser(20, 1_000);
        when(userRepository.chargeFee(USER_ID, EntryEligibility.ENTRY_FEE)).thenReturn(0);

        assertThatThrownBy(() -> registrar.register(USER_ID, TOURNAMENT)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(matchmaker);
    }

    private void givenUser(int level, long coins) {
        User user = new User("player_42", level, coins, Country.FRANCE);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
    }

    private void givenLastEntry(Instant startedAt, Instant rewardClaimedAt) {
        when(participationRepository.findLastEntry(USER_ID))
                .thenReturn(Optional.of(new LastEntry(9L, 2L, YESTERDAY_ENDS_AT, startedAt, rewardClaimedAt)));
    }

    private void givenEntrySucceeds() {
        when(userRepository.chargeFee(USER_ID, EntryEligibility.ENTRY_FEE)).thenReturn(1);
        when(matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE)).thenReturn(GROUP_ID);
    }

    private void expectRejection(ErrorCode code) {
        assertThatThrownBy(() -> registrar.register(USER_ID, TOURNAMENT))
                .isInstanceOf(EntryRejectedException.class)
                .extracting("errorCode")
                .isEqualTo(code);
        verifyNoInteractions(matchmaker);
        verify(userRepository, never()).chargeFee(anyLong(), anyLong());
    }
}
