package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.tournament.entry.EntryEligibility.Result;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EntryEligibilityTest {

    @ParameterizedTest
    @CsvSource({
        "19, 999, LEVEL_TOO_LOW",
        "19, 1000, LEVEL_TOO_LOW",
        "19, 1001, LEVEL_TOO_LOW",
        "20, 999, INSUFFICIENT_COINS",
        "20, 1000, ELIGIBLE",
        "20, 1001, ELIGIBLE",
        "21, 999, INSUFFICIENT_COINS",
        "21, 1000, ELIGIBLE",
        "21, 1001, ELIGIBLE",
        "1, 0, LEVEL_TOO_LOW"
    })
    void checksLevelFirstThenCoins(int level, long coins, Result expected) {
        assertThat(EntryEligibility.check(level, coins)).isEqualTo(expected);
    }
}
