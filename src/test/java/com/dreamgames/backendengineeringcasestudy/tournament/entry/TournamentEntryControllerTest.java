package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardEntry;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardResponse;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TournamentEntryController.class)
@Import(FixedClockConfiguration.class)
class TournamentEntryControllerTest {

    private static final String ENTRIES = "/api/v1/users/{userId}/tournament-entries";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TournamentEntryService tournamentEntryService;

    @Test
    void entersAndReturnsTheGroupLeaderboard() throws Exception {
        when(tournamentEntryService.enter(42))
                .thenReturn(new GroupLeaderboardResponse(
                        1, 3, null, List.of(new GroupLeaderboardEntry(42, "player_42", Country.FRANCE, 0))));

        mockMvc.perform(post(ENTRIES, 42))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tournamentId").value(1))
                .andExpect(jsonPath("$.groupId").value(3))
                .andExpect(jsonPath("$.startedAt").isEmpty())
                .andExpect(jsonPath("$.entries", hasSize(1)))
                .andExpect(jsonPath("$.entries[0].userId").value(42))
                .andExpect(jsonPath("$.entries[0].username").value("player_42"))
                .andExpect(jsonPath("$.entries[0].country").value("FRANCE"))
                .andExpect(jsonPath("$.entries[0].score").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    void rejectsInvalidUserId(String userId) throws Exception {
        mockMvc.perform(post(ENTRIES, userId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("userId"));
        verifyNoInteractions(tournamentEntryService);
    }

    @Test
    void returnsNotFoundForAnUnknownUser() throws Exception {
        when(tournamentEntryService.enter(42)).thenThrow(new UserNotFoundException());

        mockMvc.perform(post(ENTRIES, 42))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({
        "TOURNAMENT_NOT_ACTIVE, 409",
        "ALREADY_ENTERED, 409",
        "UNCLAIMED_REWARD, 409",
        "LEVEL_TOO_LOW, 422",
        "INSUFFICIENT_COINS, 422"
    })
    void mapsEachRejectionToTheContractStatus(ErrorCode code, int status) throws Exception {
        when(tournamentEntryService.enter(42)).thenThrow(new EntryRejectedException(code));

        mockMvc.perform(post(ENTRIES, 42))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.message").value(code.getDefaultMessage()))
                .andExpect(jsonPath("$.path").value("/api/v1/users/42/tournament-entries"));
    }

    @Test
    void rejectsGet() throws Exception {
        mockMvc.perform(get(ENTRIES, 42))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }
}
