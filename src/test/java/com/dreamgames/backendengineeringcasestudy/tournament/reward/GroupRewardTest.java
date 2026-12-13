package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class GroupRewardTest {

    @ParameterizedTest
    @CsvSource({"1, 10000", "2, 5000", "3, 0", "4, 0", "5, 0"})
    void paysTheFirstTwoPlacesOnly(int rank, long reward) {
        assertThat(GroupReward.forRank(rank)).isEqualTo(reward);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6, -1})
    void rejectsARankOutsideTheGroup(int rank) {
        assertThatThrownBy(() -> GroupReward.forRank(rank)).isInstanceOf(IllegalArgumentException.class);
    }
}
