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

    @Query(value = "SELECT id FROM participations WHERE user_id = :userId ORDER BY id DESC LIMIT 1", nativeQuery = true)
    Optional<Long> findLatestParticipationId(@Param("userId") long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value = "UPDATE participations p"
                    + " JOIN tournaments t ON t.id = p.tournament_id"
                    + " JOIN tournament_groups g ON g.id = p.group_id"
                    + " JOIN users u ON u.id = p.user_id"
                    + " SET u.coins = u.coins + :fee, p.refunded_at = :now"
                    + " WHERE p.id = :participationId AND p.refunded_at IS NULL"
                    + " AND g.started_at IS NULL AND t.ends_at <= :finalBefore",
            nativeQuery = true)
    int refund(
            @Param("participationId") long participationId,
            @Param("fee") long fee,
            @Param("now") Instant now,
            @Param("finalBefore") Instant finalBefore);

    @Query("SELECT new com.dreamgames.backendengineeringcasestudy.tournament.group.LastEntry("
            + "p.id, p.groupId, t.endsAt, g.startedAt, p.rewardClaimedAt)"
            + " FROM Participation p"
            + " JOIN Tournament t ON t.id = p.tournamentId"
            + " JOIN TournamentGroup g ON g.id = p.groupId"
            + " WHERE p.userId = :userId ORDER BY p.id DESC LIMIT 1")
    Optional<LastEntry> findLastEntry(@Param("userId") long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value = "UPDATE participations p"
                    + " JOIN users u ON u.id = p.user_id"
                    + " SET u.coins = u.coins + :reward, p.reward_claimed_at = :now"
                    + " WHERE p.id = :participationId AND p.reward_claimed_at IS NULL",
            nativeQuery = true)
    int claimReward(
            @Param("participationId") long participationId, @Param("reward") long reward, @Param("now") Instant now);
}
