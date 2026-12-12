package com.dreamgames.backendengineeringcasestudy.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    public static final int STARTING_LEVEL = 1;
    public static final long STARTING_COINS = 5_000;
    public static final long LEVEL_UP_COINS = 25;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String username;

    @Column(nullable = false)
    private int level;

    @Column(nullable = false)
    private long coins;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Country country;

    protected User() {}

    public User(String username, int level, long coins, Country country) {
        this.username = username;
        this.level = level;
        this.coins = coins;
        this.country = country;
    }

    public static User newPlayer(String username, Country country) {
        return new User(username, STARTING_LEVEL, STARTING_COINS, country);
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public int getLevel() {
        return level;
    }

    public long getCoins() {
        return coins;
    }

    public Country getCountry() {
        return country;
    }
}
