package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RewardClaimController.class)
@Import(FixedClockConfiguration.class)
class RewardClaimControllerTest {

    private static final String CLAIMS = "/api/v1/users/{userId}/reward-claims";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RewardClaimService rewardClaimService;

    @Test
    void returnsTheUpdatedProgressWithOk() throws Exception {
        when(rewardClaimService.claim(42))
                .thenReturn(new UserProgressResponse(42, "player_42", 25, 15_000, Country.FRANCE));

        mockMvc.perform(post(CLAIMS, 42))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 42, "username": "player_42", "level": 25, "coins": 15000, "country": "FRANCE"}
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @MethodSource("rejections")
    void mapsEveryRejectionToTheErrorShape(BusinessException rejection, int status, String code, String message)
            throws Exception {
        when(rewardClaimService.claim(42)).thenThrow(rejection);

        mockMvc.perform(post(CLAIMS, 42))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.path").value("/api/v1/users/42/reward-claims"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    static Stream<Arguments> rejections() {
        return Stream.of(
                Arguments.of(new UserNotFoundException(), 404, "USER_NOT_FOUND", "No user exists with this id."),
                Arguments.of(
                        new RewardRejectedException(ErrorCode.TOURNAMENT_NOT_ENDED),
                        409,
                        "TOURNAMENT_NOT_ENDED",
                        "This tournament's results are not final yet."),
                Arguments.of(
                        new RewardRejectedException(ErrorCode.NO_REWARD_TO_CLAIM),
                        409,
                        "NO_REWARD_TO_CLAIM",
                        "Your last tournament has no reward to claim."),
                Arguments.of(
                        new RewardRejectedException(ErrorCode.REWARD_ALREADY_CLAIMED),
                        409,
                        "REWARD_ALREADY_CLAIMED",
                        "You have already claimed this reward."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    void rejectsAnInvalidUserIdWithoutCallingTheService(String userId) throws Exception {
        mockMvc.perform(post(CLAIMS, userId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("userId"));
        verifyNoInteractions(rewardClaimService);
    }
}
