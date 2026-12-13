package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardEntry;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByTournamentIdAndUserId(long tournamentId, long userId);

    Optional<Participation> findByTournamentIdAndUserId(long tournamentId, long userId);

    @Query("SELECT new com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardEntry("
            + "u.id, u.username, p.country, p.score)"
            + " FROM Participation p JOIN User u ON u.id = p.userId"
            + " WHERE p.groupId = :groupId ORDER BY p.score DESC, p.lastScoredAt, p.id")
    List<GroupLeaderboardEntry> findGroupEntries(@Param("groupId") long groupId);

    @Modifying
    @Query(
            value = "UPDATE participations p"
                    + " JOIN tournaments t ON t.id = p.tournament_id"
                    + " JOIN tournament_groups g ON g.id = p.group_id"
                    + " SET p.score = p.score + 1, p.last_scored_at = :now"
                    + " WHERE t.tournament_date = :date AND p.user_id = :userId"
                    + " AND g.started_at IS NOT NULL",
            nativeQuery = true)
    int addPoint(@Param("userId") long userId, @Param("date") LocalDate date, @Param("now") Instant now);
}
