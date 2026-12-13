package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.config.TournamentProperties;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupRanking;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentSchedule;
import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.LastEntry;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RewardClaimService {

    private final UserRepository userRepository;
    private final ParticipationRepository participationRepository;
    private final FeeRefunder feeRefunder;
    private final TournamentProperties tournamentProperties;
    private final Clock clock;

    public RewardClaimService(
            UserRepository userRepository,
            ParticipationRepository participationRepository,
            FeeRefunder feeRefunder,
            TournamentProperties tournamentProperties,
            Clock clock) {
        this.userRepository = userRepository;
        this.participationRepository = participationRepository;
        this.feeRefunder = feeRefunder;
        this.tournamentProperties = tournamentProperties;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = TransactionTimeouts.WRITE_SECONDS)
    public UserProgressResponse claim(long userId) {
        // the user lock serializes one user's claims, level-ups and entries
        userRepository.findByIdForUpdate(userId).orElseThrow(UserNotFoundException::new);
        Instant now = clock.instant();
        // a refund settles a group that never filled: nothing else to claim
        if (feeRefunder.refundPending(userId, now) == 0) {
            claimLastResult(userId, now);
        }
        return UserProgressResponse.from(userRepository.findById(userId).orElseThrow(UserNotFoundException::new));
    }

    private void claimLastResult(long userId, Instant now) {
        LastEntry entry = participationRepository
                .findLastEntry(userId)
                .orElseThrow(() -> new RewardRejectedException(ErrorCode.NO_REWARD_TO_CLAIM));
        if (!TournamentSchedule.areResultsFinal(now, entry.endsAt(), tournamentProperties.resultsGrace())) {
            throw new RewardRejectedException(ErrorCode.TOURNAMENT_NOT_ENDED);
        }
        if (entry.startedAt() == null) {
            throw new RewardRejectedException(ErrorCode.NO_REWARD_TO_CLAIM);
        }
        if (entry.rewardClaimedAt() != null) {
            throw new RewardRejectedException(ErrorCode.REWARD_ALREADY_CLAIMED);
        }
        int rank = GroupRanking.rankOf(userId, participationRepository.findGroupEntries(entry.groupId()));
        if (participationRepository.claimReward(entry.participationId(), GroupReward.forRank(rank), now) == 0) {
            throw new RewardRejectedException(ErrorCode.REWARD_ALREADY_CLAIMED);
        }
    }
}
