package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentNotFoundException;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Participation;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupRankService {

    private final ParticipationRepository participationRepository;
    private final GroupLeaderboardService groupLeaderboardService;
    private final UserRepository userRepository;
    private final TournamentRepository tournamentRepository;

    public GroupRankService(
            ParticipationRepository participationRepository,
            GroupLeaderboardService groupLeaderboardService,
            UserRepository userRepository,
            TournamentRepository tournamentRepository) {
        this.participationRepository = participationRepository;
        this.groupLeaderboardService = groupLeaderboardService;
        this.userRepository = userRepository;
        this.tournamentRepository = tournamentRepository;
    }

    // the leaderboard it reads joins this transaction: same snapshot rule
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GroupRankResponse rankOf(long userId, long tournamentId) {
        Participation participation = participationRepository
                .findByTournamentIdAndUserId(tournamentId, userId)
                .orElseThrow(() -> reasonForNoParticipation(userId, tournamentId));
        GroupLeaderboardResponse leaderboard = groupLeaderboardService.leaderboardOf(participation.getGroupId());
        if (leaderboard.startedAt() == null) {
            throw new RankUnavailableException(ErrorCode.GROUP_NOT_STARTED);
        }
        int rank = GroupRanking.rankOf(userId, leaderboard.entries());
        int score = leaderboard.entries().get(rank - 1).score();
        return new GroupRankResponse(userId, tournamentId, leaderboard.groupId(), rank, score);
    }

    private BusinessException reasonForNoParticipation(long userId, long tournamentId) {
        if (!userRepository.existsById(userId)) {
            return new UserNotFoundException();
        }
        if (!tournamentRepository.existsById(tournamentId)) {
            return new TournamentNotFoundException();
        }
        return new RankUnavailableException(ErrorCode.PARTICIPATION_NOT_FOUND);
    }
}
