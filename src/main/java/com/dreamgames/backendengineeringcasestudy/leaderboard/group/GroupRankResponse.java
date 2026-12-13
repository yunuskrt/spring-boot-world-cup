package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

public record GroupRankResponse(long userId, long tournamentId, long groupId, int rank, int score) {}
