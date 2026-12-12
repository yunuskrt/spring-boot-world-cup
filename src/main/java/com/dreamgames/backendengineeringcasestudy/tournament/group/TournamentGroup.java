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

    protected TournamentGroup() {}

    private TournamentGroup(long tournamentId) {
        this.tournamentId = tournamentId;
    }

    public static TournamentGroup openIn(long tournamentId) {
        return new TournamentGroup(tournamentId);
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
}
