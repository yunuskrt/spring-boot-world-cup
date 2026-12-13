package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.config.TournamentProperties;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardEntry;
import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.LastEntry;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class RewardClaimServiceTest {

    private static final long USER_ID = 42L;
    private static final long PARTICIPATION_ID = 9L;
    private static final long GROUP_ID = 3L;
    private static final Instant NOW = Instant.parse("2026-12-12T20:01:00Z");
    private static final Instant ENDS_AT = Instant.parse("2026-12-12T20:00:00Z");
    private static final Instant STARTED_AT = Instant.parse("2026-12-12T08:00:00Z");

    private final UserRepository userRepository = mock(UserRepository.class);
    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final FeeRefunder feeRefunder = mock(FeeRefunder.class);
    private final RewardClaimService service = new RewardClaimService(
            userRepository,
            participationRepository,
            feeRefunder,
            new TournamentProperties(Duration.ofMinutes(1)),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private User user;

    @BeforeEach
    void setUp() {
        user = new User("player_42", 25, 5_000, Country.FRANCE);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    @Test
    void anUnknownUserIsRejectedBeforeAnythingElse() {
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.claim(USER_ID)).isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(feeRefunder, participationRepository);
    }

    @Test
    void aRefundSettlesTheClaimAndNothingElseIsClaimed() {
        when(feeRefunder.refundPending(USER_ID, NOW)).thenReturn(1_000L);

        assertThat(service.claim(USER_ID)).isEqualTo(UserProgressResponse.from(user));
        verifyNoInteractions(participationRepository);
    }

    @Test
    void aUserWhoNeverEnteredHasNothingToClaim() {
        when(participationRepository.findLastEntry(USER_ID)).thenReturn(Optional.empty());

        expectRejection(ErrorCode.NO_REWARD_TO_CLAIM);
    }

    @Test
    void resultsThatAreNotFinalCannotBeClaimed() {
        givenLastEntry(NOW.minusSeconds(59), STARTED_AT, null);

        expectRejection(ErrorCode.TOURNAMENT_NOT_ENDED);
    }

    @Test
    void aGroupThatNeverStartedHasNothingToClaim() {
        givenLastEntry(ENDS_AT, null, null);

        expectRejection(ErrorCode.NO_REWARD_TO_CLAIM);
    }

    @Test
    void aClaimedResultCannotBeClaimedAgain() {
        givenLastEntry(ENDS_AT, STARTED_AT, NOW.minusSeconds(10));

        expectRejection(ErrorCode.REWARD_ALREADY_CLAIMED);
    }

    @Test
    void secondPlaceClaimsFiveThousandAfterTheLockAndTheRefund() {
        givenLastEntry(ENDS_AT, STARTED_AT, null);
        givenPlace(2);
        when(participationRepository.claimReward(PARTICIPATION_ID, 5_000, NOW)).thenReturn(2);

        assertThat(service.claim(USER_ID)).isEqualTo(UserProgressResponse.from(user));

        InOrder order = inOrder(userRepository, feeRefunder, participationRepository);
        order.verify(userRepository).findByIdForUpdate(USER_ID);
        order.verify(feeRefunder).refundPending(USER_ID, NOW);
        order.verify(participationRepository).findLastEntry(USER_ID);
        order.verify(participationRepository).claimReward(PARTICIPATION_ID, 5_000, NOW);
        order.verify(userRepository).findById(USER_ID);
    }

    @Test
    void fourthPlaceClaimsWithNoCoins() {
        givenLastEntry(ENDS_AT, STARTED_AT, null);
        givenPlace(4);
        when(participationRepository.claimReward(PARTICIPATION_ID, 0, NOW)).thenReturn(1);

        assertThat(service.claim(USER_ID)).isEqualTo(UserProgressResponse.from(user));
        verify(participationRepository).claimReward(PARTICIPATION_ID, 0, NOW);
    }

    @Test
    void aClaimThatChangesNoRowIsAlreadyClaimed() {
        givenLastEntry(ENDS_AT, STARTED_AT, null);
        givenPlace(1);
        when(participationRepository.claimReward(PARTICIPATION_ID, 10_000, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.claim(USER_ID))
                .isInstanceOf(RewardRejectedException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.REWARD_ALREADY_CLAIMED);
    }

    private void givenLastEntry(Instant endsAt, Instant startedAt, Instant rewardClaimedAt) {
        when(participationRepository.findLastEntry(USER_ID))
                .thenReturn(Optional.of(new LastEntry(PARTICIPATION_ID, GROUP_ID, endsAt, startedAt, rewardClaimedAt)));
    }

    private void givenPlace(int place) {
        List<GroupLeaderboardEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            long userId = i == place ? USER_ID : 100 + i;
            entries.add(new GroupLeaderboardEntry(userId, "player_" + userId, Country.values()[i - 1], 10 - i));
        }
        when(participationRepository.findGroupEntries(GROUP_ID)).thenReturn(entries);
    }

    private void expectRejection(ErrorCode code) {
        assertThatThrownBy(() -> service.claim(USER_ID))
                .isInstanceOf(RewardRejectedException.class)
                .extracting("errorCode")
                .isEqualTo(code);
        verify(participationRepository, never()).claimReward(anyLong(), anyLong(), any());
    }
}
