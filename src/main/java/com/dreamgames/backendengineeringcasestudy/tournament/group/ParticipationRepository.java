package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.leaderboard.GroupLeaderboardEntry;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByTournamentIdAndUserId(long tournamentId, long userId);

    @Query("SELECT new com.dreamgames.backendengineeringcasestudy.leaderboard.GroupLeaderboardEntry("
            + "u.id, u.username, p.country, p.score)"
            + " FROM Participation p JOIN User u ON u.id = p.userId"
            + " WHERE p.groupId = :groupId ORDER BY p.score DESC, p.id")
    List<GroupLeaderboardEntry> findGroupEntries(@Param("groupId") long groupId);
}
