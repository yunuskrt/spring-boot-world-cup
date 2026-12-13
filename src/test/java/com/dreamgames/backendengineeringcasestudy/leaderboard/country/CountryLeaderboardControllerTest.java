package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CountryLeaderboardController.class)
@Import(FixedClockConfiguration.class)
class CountryLeaderboardControllerTest {

    private static final String LEADERBOARD = "/api/v1/tournaments/{tournamentId}/country-leaderboard";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CountryLeaderboardService countryLeaderboardService;

    @Test
    void returnsExactlyTheContractShapeInTheServicesOrder() throws Exception {
        when(countryLeaderboardService.leaderboardOf(3))
                .thenReturn(new CountryLeaderboardResponse(
                        3,
                        CountryRanking.of(List.of(
                                new CountryLeaderboardEntry(Country.GERMANY, 3_000_000_000L),
                                new CountryLeaderboardEntry(Country.TURKEY, 97)))));

        mockMvc.perform(get(LEADERBOARD, 3))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "tournamentId": 3,
                          "entries": [
                            {"country": "GERMANY", "score": 3000000000},
                            {"country": "TURKEY", "score": 97},
                            {"country": "UNITED_STATES", "score": 0},
                            {"country": "UNITED_KINGDOM", "score": 0},
                            {"country": "FRANCE", "score": 0}
                          ]
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void returnsNotFoundForAnUnknownTournament() throws Exception {
        when(countryLeaderboardService.leaderboardOf(3)).thenThrow(new TournamentNotFoundException());

        mockMvc.perform(get(LEADERBOARD, 3))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TOURNAMENT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("No tournament exists with this id."))
                .andExpect(jsonPath("$.path").value("/api/v1/tournaments/3/country-leaderboard"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    void rejectsInvalidTournamentId(String tournamentId) throws Exception {
        mockMvc.perform(get(LEADERBOARD, tournamentId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("tournamentId"));
        verifyNoInteractions(countryLeaderboardService);
    }
}
