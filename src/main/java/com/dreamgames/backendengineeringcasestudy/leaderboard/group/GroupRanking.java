package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import java.util.List;

public final class GroupRanking {

    private GroupRanking() {}

    public static int rankOf(long userId, List<GroupLeaderboardEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).userId() == userId) {
                return i + 1;
            }
        }
        throw new IllegalStateException("Participant missing from their group's leaderboard");
    }
}
