package com.dreamgames.backendengineeringcasestudy.tournament.group;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "tournament_groups")
public class TournamentGroup {

    public static final int SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tournament_id", nullable = false)
    private long tournamentId;

    @Column(name = "member_count", nullable = false)
    private int memberCount;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "lane", nullable = false)
    private int lane;

    protected TournamentGroup() {}

    private TournamentGroup(long tournamentId, int lane) {
        this.tournamentId = tournamentId;
        this.lane = lane;
    }

    public static TournamentGroup openIn(long tournamentId, int lane) {
        return new TournamentGroup(tournamentId, lane);
    }

    public Long getId() {
        return id;
    }

    public long getTournamentId() {
        return tournamentId;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public int getLane() {
        return lane;
    }
}
