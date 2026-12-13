package com.dreamgames.backendengineeringcasestudy.tournament.group;

import java.time.Instant;

public record LastEntry(
        long participationId, long groupId, Instant endsAt, Instant startedAt, Instant rewardClaimedAt) {}
