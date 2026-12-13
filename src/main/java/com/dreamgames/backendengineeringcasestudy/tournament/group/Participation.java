package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "participations")
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tournament_id", nullable = false)
    private long tournamentId;

    @Column(name = "group_id", nullable = false)
    private long groupId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Country country;

    @Column(nullable = false)
    private int score;

    @Column(name = "last_scored_at")
    private Instant lastScoredAt;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "reward_claimed_at")
    private Instant rewardClaimedAt;

    protected Participation() {}

    public Participation(long tournamentId, long groupId, long userId, Country country) {
        this.tournamentId = tournamentId;
        this.groupId = groupId;
        this.userId = userId;
        this.country = country;
    }

    public Long getId() {
        return id;
    }

    public long getTournamentId() {
        return tournamentId;
    }

    public long getGroupId() {
        return groupId;
    }

    public long getUserId() {
        return userId;
    }

    public Country getCountry() {
        return country;
    }

    public int getScore() {
        return score;
    }

    public Instant getLastScoredAt() {
        return lastScoredAt;
    }

    public Instant getRefundedAt() {
        return refundedAt;
    }

    public Instant getRewardClaimedAt() {
        return rewardClaimedAt;
    }
}
