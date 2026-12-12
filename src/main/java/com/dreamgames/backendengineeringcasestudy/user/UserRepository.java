package com.dreamgames.backendengineeringcasestudy.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE User u SET u.level = u.level + 1, u.coins = u.coins + :coins WHERE u.id = :id")
    int levelUp(@Param("id") long id, @Param("coins") long coins);
}
