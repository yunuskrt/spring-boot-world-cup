package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tournaments")
public class CountryLeaderboardController {

    private final CountryLeaderboardService countryLeaderboardService;

    public CountryLeaderboardController(CountryLeaderboardService countryLeaderboardService) {
        this.countryLeaderboardService = countryLeaderboardService;
    }

    @GetMapping("/{tournamentId}/country-leaderboard")
    public CountryLeaderboardResponse leaderboard(@PathVariable @Positive long tournamentId) {
        return countryLeaderboardService.leaderboardOf(tournamentId);
    }
}
