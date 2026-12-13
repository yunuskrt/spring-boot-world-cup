package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Embeddable
public record CountryScoreId(
        @Column(name = "tournament_id") long tournamentId,

        @Enumerated(EnumType.STRING) @Column(name = "country", length = 20)
        Country country,

        @Column(name = "shard") int shard) {}
