package com.dreamgames.backendengineeringcasestudy.tournament.group;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TournamentGroupRepository extends JpaRepository<TournamentGroup, Long> {

    @Query(
            value = "SELECT lane FROM matchmaking_locks WHERE name = :name AND lane = :lane FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<Integer> tryLockLane(@Param("name") String name, @Param("lane") int lane);

    // the primary key order: InnoDB stops at the first row it can lock
    @Query(
            value =
                    "SELECT lane FROM matchmaking_locks WHERE name = :name ORDER BY lane LIMIT 1 FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<Integer> tryLockAnyLane(@Param("name") String name);

    @Query(
            value = "SELECT lane FROM matchmaking_locks WHERE name = :name AND lane = :lane FOR UPDATE",
            nativeQuery = true)
    Integer lockLane(@Param("name") String name, @Param("lane") int lane);

    // a hint read without locks: the lane of the oldest group to join
    @Query(
            value = "SELECT g.lane FROM tournament_groups g"
                    + " WHERE g.tournament_id = :tournamentId AND g.started_at IS NULL"
                    + " AND NOT EXISTS (SELECT 1 FROM participations p"
                    + " WHERE p.group_id = g.id AND p.country = :country)"
                    + " ORDER BY g.id LIMIT 1",
            nativeQuery = true)
    Optional<Integer> findOpenLaneWithout(@Param("tournamentId") long tournamentId, @Param("country") String country);

    @Query(
            value = "SELECT g.id FROM tournament_groups g"
                    + " WHERE g.tournament_id = :tournamentId AND g.lane = :lane AND g.started_at IS NULL"
                    + " AND NOT EXISTS (SELECT 1 FROM participations p"
                    + " WHERE p.group_id = g.id AND p.country = :country)"
                    + " ORDER BY g.id LIMIT 1",
            nativeQuery = true)
    Optional<Long> findOpenGroupWithout(
            @Param("tournamentId") long tournamentId, @Param("lane") int lane, @Param("country") String country);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE TournamentGroup g SET g.memberCount = g.memberCount + 1 WHERE g.id = :groupId")
    int addMember(@Param("groupId") long groupId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE TournamentGroup g SET g.startedAt = :now"
            + " WHERE g.id = :groupId AND g.memberCount = :size AND g.startedAt IS NULL"
            + " AND EXISTS (SELECT 1 FROM Tournament t WHERE t.id = g.tournamentId AND t.endsAt > :now)")
    int markStarted(@Param("groupId") long groupId, @Param("now") Instant now, @Param("size") int size);
}
