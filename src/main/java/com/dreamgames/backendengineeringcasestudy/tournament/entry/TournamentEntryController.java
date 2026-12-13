package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardResponse;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TournamentEntryController {

    private final TournamentEntryService tournamentEntryService;

    public TournamentEntryController(TournamentEntryService tournamentEntryService) {
        this.tournamentEntryService = tournamentEntryService;
    }

    @PostMapping("/api/v1/users/{userId}/tournament-entries")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupLeaderboardResponse enter(@PathVariable @Positive long userId) {
        return tournamentEntryService.enter(userId);
    }
}
