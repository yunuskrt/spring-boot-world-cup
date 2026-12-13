package com.dreamgames.backendengineeringcasestudy.leaderboard.country;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CountryScoreRepository extends Repository<CountryScore, CountryScoreId> {

    // MySQL reports 1 row for an insert and 2 for an update
    @Modifying
    @Query(
            value = "INSERT INTO country_scores (tournament_id, country, shard, score)"
                    + " SELECT p.tournament_id, p.country, :shard, 1"
                    + " FROM participations p JOIN tournaments t ON t.id = p.tournament_id"
                    + " WHERE t.tournament_date = :date AND p.user_id = :userId"
                    + " ON DUPLICATE KEY UPDATE score = country_scores.score + 1",
            nativeQuery = true)
    int addPoint(@Param("userId") long userId, @Param("date") LocalDate date, @Param("shard") int shard);

    @Query("SELECT new com.dreamgames.backendengineeringcasestudy.leaderboard.country.CountryLeaderboardEntry("
            + "s.id.country, SUM(s.score))"
            + " FROM CountryScore s WHERE s.id.tournamentId = :tournamentId GROUP BY s.id.country")
    List<CountryLeaderboardEntry> findTotals(@Param("tournamentId") long tournamentId);
}
