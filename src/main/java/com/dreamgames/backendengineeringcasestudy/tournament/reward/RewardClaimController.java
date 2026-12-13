package com.dreamgames.backendengineeringcasestudy.tournament.reward;

import com.dreamgames.backendengineeringcasestudy.user.UserProgressResponse;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RewardClaimController {

    private final RewardClaimService rewardClaimService;

    public RewardClaimController(RewardClaimService rewardClaimService) {
        this.rewardClaimService = rewardClaimService;
    }

    @PostMapping("/api/v1/users/{userId}/reward-claims")
    public UserProgressResponse claim(@PathVariable @Positive long userId) {
        return rewardClaimService.claim(userId);
    }
}
