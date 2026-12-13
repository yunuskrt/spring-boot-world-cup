package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentGroup;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupLeaderboardService {

    private final TournamentGroupRepository groupRepository;
    private final ParticipationRepository participationRepository;

    public GroupLeaderboardService(
            TournamentGroupRepository groupRepository, ParticipationRepository participationRepository) {
        this.groupRepository = groupRepository;
        this.participationRepository = participationRepository;
    }

    // one snapshot, so startedAt and the entries agree; the pool default is RC
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GroupLeaderboardResponse leaderboardOf(long groupId) {
        TournamentGroup group = groupRepository.findById(groupId).orElseThrow(GroupNotFoundException::new);
        return new GroupLeaderboardResponse(
                group.getTournamentId(),
                groupId,
                group.getStartedAt(),
                participationRepository.findGroupEntries(groupId));
    }
}
