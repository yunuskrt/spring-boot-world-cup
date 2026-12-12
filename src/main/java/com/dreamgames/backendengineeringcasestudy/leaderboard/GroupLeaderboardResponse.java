package com.dreamgames.backendengineeringcasestudy.leaderboard;

import java.time.Instant;
import java.util.List;

public record GroupLeaderboardResponse(
        long tournamentId, long groupId, Instant startedAt, List<GroupLeaderboardEntry> entries) {}
