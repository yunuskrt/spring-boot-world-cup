package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountryRankingTest {

    @Test
    void listsEveryCountryWithZeroWhenNobodyScored() {
        assertThat(CountryRanking.of(List.of()))
                .containsExactly(
                        entry(Country.TURKEY, 0),
                        entry(Country.UNITED_STATES, 0),
                        entry(Country.UNITED_KINGDOM, 0),
                        entry(Country.FRANCE, 0),
                        entry(Country.GERMANY, 0));
    }

    @Test
    void sortsHighestFirstAndAddsMissingCountriesWithZero() {
        assertThat(CountryRanking.of(
                        List.of(entry(Country.UNITED_STATES, 4), entry(Country.GERMANY, 11), entry(Country.FRANCE, 9))))
                .containsExactly(
                        entry(Country.GERMANY, 11),
                        entry(Country.FRANCE, 9),
                        entry(Country.UNITED_STATES, 4),
                        entry(Country.TURKEY, 0),
                        entry(Country.UNITED_KINGDOM, 0));
    }

    @Test
    void tiedCountriesFollowTheCountryOrder() {
        assertThat(CountryRanking.of(List.of(
                        entry(Country.GERMANY, 7),
                        entry(Country.UNITED_KINGDOM, 7),
                        entry(Country.TURKEY, 2),
                        entry(Country.FRANCE, 7),
                        entry(Country.UNITED_STATES, 2))))
                .containsExactly(
                        entry(Country.UNITED_KINGDOM, 7),
                        entry(Country.FRANCE, 7),
                        entry(Country.GERMANY, 7),
                        entry(Country.TURKEY, 2),
                        entry(Country.UNITED_STATES, 2));
    }

    @Test
    void ranksTotalsAboveTheIntRange() {
        long large = Integer.MAX_VALUE + 1L;

        assertThat(CountryRanking.of(List.of(entry(Country.TURKEY, large - 1), entry(Country.GERMANY, large))))
                .startsWith(entry(Country.GERMANY, large), entry(Country.TURKEY, large - 1));
    }

    private static CountryLeaderboardEntry entry(Country country, long score) {
        return new CountryLeaderboardEntry(country, score);
    }
}
