package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.time.Instant;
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

@WebMvcTest(GroupLeaderboardController.class)
@Import(FixedClockConfiguration.class)
class GroupLeaderboardControllerTest {

    private static final String LEADERBOARD = "/api/v1/groups/{groupId}/leaderboard";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupLeaderboardService groupLeaderboardService;

    @Test
    void returnsExactlyTheContractShapeInTheServicesOrder() throws Exception {
        when(groupLeaderboardService.leaderboardOf(3))
                .thenReturn(new GroupLeaderboardResponse(
                        1,
                        3,
                        Instant.parse("2026-12-12T09:00:00Z"),
                        List.of(
                                new GroupLeaderboardEntry(42, "player_42", Country.FRANCE, 5),
                                new GroupLeaderboardEntry(7, "player_7", Country.TURKEY, 2))));

        mockMvc.perform(get(LEADERBOARD, 3))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "tournamentId": 1,
                          "groupId": 3,
                          "startedAt": "2026-12-12T09:00:00Z",
                          "entries": [
                            {"userId": 42, "username": "player_42", "country": "FRANCE", "score": 5},
                            {"userId": 7, "username": "player_7", "country": "TURKEY", "score": 2}
                          ]
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void showsANullStartForAWaitingGroup() throws Exception {
        when(groupLeaderboardService.leaderboardOf(3))
                .thenReturn(new GroupLeaderboardResponse(
                        1, 3, null, List.of(new GroupLeaderboardEntry(42, "player_42", Country.FRANCE, 0))));

        mockMvc.perform(get(LEADERBOARD, 3))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "tournamentId": 1,
                          "groupId": 3,
                          "startedAt": null,
                          "entries": [{"userId": 42, "username": "player_42", "country": "FRANCE", "score": 0}]
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void returnsNotFoundForAnUnknownGroup() throws Exception {
        when(groupLeaderboardService.leaderboardOf(3)).thenThrow(new GroupNotFoundException());

        mockMvc.perform(get(LEADERBOARD, 3))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("No tournament group exists with this id."))
                .andExpect(jsonPath("$.path").value("/api/v1/groups/3/leaderboard"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    void rejectsInvalidGroupId(String groupId) throws Exception {
        mockMvc.perform(get(LEADERBOARD, groupId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("groupId"));
        verifyNoInteractions(groupLeaderboardService);
    }
}
