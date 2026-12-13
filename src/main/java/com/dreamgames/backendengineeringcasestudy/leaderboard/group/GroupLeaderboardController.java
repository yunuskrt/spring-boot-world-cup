package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/groups")
public class GroupLeaderboardController {

    private final GroupLeaderboardService groupLeaderboardService;

    public GroupLeaderboardController(GroupLeaderboardService groupLeaderboardService) {
        this.groupLeaderboardService = groupLeaderboardService;
    }

    @GetMapping("/{groupId}/leaderboard")
    public GroupLeaderboardResponse leaderboard(@PathVariable @Positive long groupId) {
        return groupLeaderboardService.leaderboardOf(groupId);
    }
}
