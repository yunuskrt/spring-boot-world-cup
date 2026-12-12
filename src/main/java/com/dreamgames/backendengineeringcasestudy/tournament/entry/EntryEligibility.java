package com.dreamgames.backendengineeringcasestudy.tournament.entry;

public final class EntryEligibility {

    public static final int MINIMUM_LEVEL = 20;
    public static final long ENTRY_FEE = 1_000;

    public enum Result {
        ELIGIBLE,
        LEVEL_TOO_LOW,
        INSUFFICIENT_COINS
    }

    private EntryEligibility() {}

    public static Result check(int level, long coins) {
        if (level < MINIMUM_LEVEL) {
            return Result.LEVEL_TOO_LOW;
        }
        if (coins < ENTRY_FEE) {
            return Result.INSUFFICIENT_COINS;
        }
        return Result.ELIGIBLE;
    }
}
