package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(GroupRankController.class)
@Import(FixedClockConfiguration.class)
class GroupRankControllerTest {

    private static final String RANK = "/api/v1/users/{userId}/tournaments/{tournamentId}/rank";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupRankService groupRankService;

    @Test
    void returnsExactlyTheContractShape() throws Exception {
        when(groupRankService.rankOf(42, 7)).thenReturn(new GroupRankResponse(42, 7, 3, 2, 5));

        mockMvc.perform(get(RANK, 42, 7))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"userId": 42, "tournamentId": 7, "groupId": 3, "rank": 2, "score": 5}
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @MethodSource("rejections")
    void mapsEveryRejectionToTheErrorShape(BusinessException rejection, int status, String code, String message)
            throws Exception {
        when(groupRankService.rankOf(42, 7)).thenThrow(rejection);

        mockMvc.perform(get(RANK, 42, 7))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.path").value("/api/v1/users/42/tournaments/7/rank"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    static Stream<Arguments> rejections() {
        return Stream.of(
                Arguments.of(new UserNotFoundException(), 404, "USER_NOT_FOUND", "No user exists with this id."),
                Arguments.of(
                        new TournamentNotFoundException(),
                        404,
                        "TOURNAMENT_NOT_FOUND",
                        "No tournament exists with this id."),
                Arguments.of(
                        new RankUnavailableException(ErrorCode.PARTICIPATION_NOT_FOUND),
                        404,
                        "PARTICIPATION_NOT_FOUND",
                        "This user did not enter this tournament."),
                Arguments.of(
                        new RankUnavailableException(ErrorCode.GROUP_NOT_STARTED),
                        409,
                        "GROUP_NOT_STARTED",
                        "This group has not started, so it has no ranks."));
    }

    @ParameterizedTest
    @CsvSource({
        "0, 7, userId",
        "-1, 7, userId",
        "abc, 7, userId",
        "42, 0, tournamentId",
        "42, -1, tournamentId",
        "42, abc, tournamentId"
    })
    void rejectsAnInvalidId(String userId, String tournamentId, String field) throws Exception {
        mockMvc.perform(get(RANK, userId, tournamentId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(groupRankService);
    }
}
