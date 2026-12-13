package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "country_scores")
public class CountryScore {

    // a country's total is split over rows so its players rarely queue
    public static final int SHARDS = 16;

    @EmbeddedId
    private CountryScoreId id;

    @Column(name = "score", nullable = false)
    private long score;

    protected CountryScore() {}

    public static int shardOf(long userId) {
        return (int) (userId % SHARDS);
    }
}
