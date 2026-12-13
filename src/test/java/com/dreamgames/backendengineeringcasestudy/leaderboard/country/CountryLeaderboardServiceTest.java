package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.tournament.TournamentNotFoundException;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentRepository;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountryLeaderboardServiceTest {

    private static final long TOURNAMENT_ID = 7L;

    private final TournamentRepository tournamentRepository = mock(TournamentRepository.class);
    private final CountryScoreRepository countryScoreRepository = mock(CountryScoreRepository.class);
    private final CountryLeaderboardService service =
            new CountryLeaderboardService(tournamentRepository, countryScoreRepository);

    @Test
    void returnsTheRankedTotalsOfTheTournament() {
        List<CountryLeaderboardEntry> totals =
                List.of(new CountryLeaderboardEntry(Country.TURKEY, 2), new CountryLeaderboardEntry(Country.FRANCE, 5));
        when(tournamentRepository.existsById(TOURNAMENT_ID)).thenReturn(true);
        when(countryScoreRepository.findTotals(TOURNAMENT_ID)).thenReturn(totals);

        assertThat(service.leaderboardOf(TOURNAMENT_ID))
                .isEqualTo(new CountryLeaderboardResponse(TOURNAMENT_ID, CountryRanking.of(totals)));
    }

    @Test
    void unknownTournamentThrowsTournamentNotFoundAndReadsNoTotals() {
        when(tournamentRepository.existsById(TOURNAMENT_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.leaderboardOf(TOURNAMENT_ID)).isInstanceOf(TournamentNotFoundException.class);
        verifyNoInteractions(countryScoreRepository);
    }
}
