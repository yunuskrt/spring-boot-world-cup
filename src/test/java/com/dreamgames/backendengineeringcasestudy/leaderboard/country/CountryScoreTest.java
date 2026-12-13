package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CountryScoreTest {

    @ParameterizedTest
    @CsvSource({"1, 1", "15, 15", "16, 0", "17, 1"})
    void shardFollowsTheUserId(long userId, int shard) {
        assertThat(CountryScore.shardOf(userId)).isEqualTo(shard);
    }

    @Test
    void shardStaysInRangeForLargeIds() {
        assertThat(LongStream.rangeClosed(Long.MAX_VALUE - CountryScore.SHARDS, Long.MAX_VALUE - 1)
                        .map(CountryScore::shardOf))
                .hasSize(CountryScore.SHARDS)
                .doesNotHaveDuplicates()
                .allMatch(shard -> shard >= 0 && shard < CountryScore.SHARDS);
    }
}
