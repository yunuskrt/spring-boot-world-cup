package com.dreamgames.backendengineeringcasestudy.leaderboard;

import java.util.List;

public record CountryLeaderboardResponse(long tournamentId, List<CountryLeaderboardEntry> entries) {}
