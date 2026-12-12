package com.dreamgames.backendengineeringcasestudy.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "tournaments")
public class Tournament {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tournament_date", nullable = false)
    private LocalDate date;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    protected Tournament() {}

    private Tournament(LocalDate date, Instant startsAt, Instant endsAt) {
        this.date = date;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public static Tournament forDate(LocalDate date) {
        return new Tournament(date, TournamentSchedule.startOf(date), TournamentSchedule.endOf(date));
    }

    public Long getId() {
        return id;
    }

    public LocalDate getDate() {
        return date;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }
}
