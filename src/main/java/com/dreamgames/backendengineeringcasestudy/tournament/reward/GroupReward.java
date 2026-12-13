package com.dreamgames.backendengineeringcasestudy.tournament.reward;

public final class GroupReward {

    private static final long FIRST_PLACE = 10_000;
    private static final long SECOND_PLACE = 5_000;

    private static final int LAST_PLACE = 5;

    private GroupReward() {}

    public static long forRank(int rank) {
        if (rank < 1 || rank > LAST_PLACE) {
            throw new IllegalArgumentException("A group rank is between 1 and " + LAST_PLACE + ": " + rank);
        }
        return switch (rank) {
            case 1 -> FIRST_PLACE;
            case 2 -> SECOND_PLACE;
            default -> 0;
        };
    }
}
