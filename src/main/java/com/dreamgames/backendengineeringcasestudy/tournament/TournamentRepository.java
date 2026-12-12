package com.dreamgames.backendengineeringcasestudy.tournament;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TournamentRepository extends JpaRepository<Tournament, Long> {

    Optional<Tournament> findByDate(LocalDate date);

    @Transactional
    @Modifying
    @Query(
            value = "INSERT INTO tournaments (tournament_date, starts_at, ends_at)"
                    + " VALUES (:date, :startsAt, :endsAt) ON DUPLICATE KEY UPDATE id = id",
            nativeQuery = true)
    int insertIfAbsent(
            @Param("date") LocalDate date, @Param("startsAt") Instant startsAt, @Param("endsAt") Instant endsAt);
}
