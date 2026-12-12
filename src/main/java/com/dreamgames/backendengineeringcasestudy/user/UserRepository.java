package com.dreamgames.backendengineeringcasestudy.user;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE User u SET u.level = u.level + 1, u.coins = u.coins + :coins WHERE u.id = :id")
    int levelUp(@Param("id") long id, @Param("coins") long coins);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE User u SET u.coins = u.coins - :fee WHERE u.id = :id AND u.coins >= :fee")
    int chargeFee(@Param("id") long id, @Param("fee") long fee);
}
