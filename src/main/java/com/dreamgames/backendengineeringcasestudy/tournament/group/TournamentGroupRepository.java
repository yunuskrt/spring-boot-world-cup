package com.dreamgames.backendengineeringcasestudy.tournament.group;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TournamentGroupRepository extends JpaRepository<TournamentGroup, Long> {

    @Query(value = "SELECT name FROM matchmaking_locks WHERE name = :name FOR UPDATE", nativeQuery = true)
    String lock(@Param("name") String name);

    @Query(
            value = "SELECT g.id FROM tournament_groups g"
                    + " WHERE g.tournament_id = :tournamentId AND g.started_at IS NULL"
                    + " AND NOT EXISTS (SELECT 1 FROM participations p"
                    + " WHERE p.group_id = g.id AND p.country = :country)"
                    + " ORDER BY g.id LIMIT 1",
            nativeQuery = true)
    Optional<Long> findOpenGroupWithout(@Param("tournamentId") long tournamentId, @Param("country") String country);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE TournamentGroup g SET g.memberCount = g.memberCount + 1 WHERE g.id = :groupId")
    int addMember(@Param("groupId") long groupId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE TournamentGroup g SET g.startedAt = :now"
            + " WHERE g.id = :groupId AND g.memberCount = :size AND g.startedAt IS NULL"
            + " AND EXISTS (SELECT 1 FROM Tournament t WHERE t.id = g.tournamentId AND t.endsAt > :now)")
    int markStarted(@Param("groupId") long groupId, @Param("now") Instant now, @Param("size") int size);
}
