package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class CountryRanking {

    private static final Comparator<CountryLeaderboardEntry> HIGHEST_FIRST = Comparator.comparingLong(
                    CountryLeaderboardEntry::score)
            .reversed()
            .thenComparing(CountryLeaderboardEntry::country);

    private CountryRanking() {}

    public static List<CountryLeaderboardEntry> of(List<CountryLeaderboardEntry> totals) {
        Map<Country, Long> scores = new EnumMap<>(Country.class);
        for (Country country : Country.values()) {
            scores.put(country, 0L);
        }
        totals.forEach(total -> scores.put(total.country(), total.score()));
        return scores.entrySet().stream()
                .map(entry -> new CountryLeaderboardEntry(entry.getKey(), entry.getValue()))
                .sorted(HIGHEST_FIRST)
                .toList();
    }
}
