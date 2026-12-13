package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GroupRankingTest {

    private static final List<GroupLeaderboardEntry> ENTRIES = List.of(
            new GroupLeaderboardEntry(40, "player_40", Country.FRANCE, 6),
            new GroupLeaderboardEntry(10, "player_10", Country.TURKEY, 4),
            new GroupLeaderboardEntry(30, "player_30", Country.UNITED_KINGDOM, 4),
            new GroupLeaderboardEntry(50, "player_50", Country.GERMANY, 1),
            new GroupLeaderboardEntry(20, "player_20", Country.UNITED_STATES, 0));

    @ParameterizedTest
    @CsvSource({"40, 1", "50, 4", "20, 5"})
    void rankIsThePositionInTheList(long userId, int rank) {
        assertThat(GroupRanking.rankOf(userId, ENTRIES)).isEqualTo(rank);
    }

    @Test
    void tiedScoresGetDifferentRanksInListOrder() {
        assertThat(GroupRanking.rankOf(10, ENTRIES)).isEqualTo(2);
        assertThat(GroupRanking.rankOf(30, ENTRIES)).isEqualTo(3);
    }

    @Test
    void aUserMissingFromTheListIsABug() {
        assertThatThrownBy(() -> GroupRanking.rankOf(99, ENTRIES)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> GroupRanking.rankOf(40, List.of())).isInstanceOf(IllegalStateException.class);
    }
}
