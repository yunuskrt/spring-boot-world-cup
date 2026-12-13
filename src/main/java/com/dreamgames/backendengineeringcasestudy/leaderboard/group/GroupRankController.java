package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/{userId}/tournaments/{tournamentId}")
public class GroupRankController {

    private final GroupRankService groupRankService;

    public GroupRankController(GroupRankService groupRankService) {
        this.groupRankService = groupRankService;
    }

    @GetMapping("/rank")
    public GroupRankResponse rank(@PathVariable @Positive long userId, @PathVariable @Positive long tournamentId) {
        return groupRankService.rankOf(userId, tournamentId);
    }
}
