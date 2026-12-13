package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardResponse;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardService;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentInfo;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import org.springframework.stereotype.Service;

@Service
public class TournamentEntryService {

    private final UserRepository userRepository;
    private final TournamentService tournamentService;
    private final EntryRegistrar entryRegistrar;
    private final GroupLeaderboardService groupLeaderboardService;

    public TournamentEntryService(
            UserRepository userRepository,
            TournamentService tournamentService,
            EntryRegistrar entryRegistrar,
            GroupLeaderboardService groupLeaderboardService) {
        this.userRepository = userRepository;
        this.tournamentService = tournamentService;
        this.entryRegistrar = entryRegistrar;
        this.groupLeaderboardService = groupLeaderboardService;
    }

    // no transaction here: currentTournament() must run outside one
    public GroupLeaderboardResponse enter(long userId) {
        if (!userRepository.existsById(userId)) {
            throw new UserNotFoundException();
        }
        TournamentInfo tournament = tournamentService
                .currentTournament()
                .orElseThrow(() -> new EntryRejectedException(ErrorCode.TOURNAMENT_NOT_ACTIVE));
        long groupId = entryRegistrar.register(userId, tournament);
        return groupLeaderboardService.leaderboardOf(groupId);
    }
}
