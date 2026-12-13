package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import java.util.List;

public record CountryLeaderboardResponse(long tournamentId, List<CountryLeaderboardEntry> entries) {}
