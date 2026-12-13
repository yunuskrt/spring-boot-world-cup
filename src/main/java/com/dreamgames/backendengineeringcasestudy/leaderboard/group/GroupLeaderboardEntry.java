package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import com.dreamgames.backendengineeringcasestudy.user.Country;

public record GroupLeaderboardEntry(long userId, String username, Country country, int score) {}
