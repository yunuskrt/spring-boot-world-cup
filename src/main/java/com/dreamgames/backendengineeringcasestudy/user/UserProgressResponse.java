package com.dreamgames.backendengineeringcasestudy.user;

public record UserProgressResponse(long id, String username, int level, long coins, Country country) {

    public static UserProgressResponse from(User user) {
        return new UserProgressResponse(
                user.getId(), user.getUsername(), user.getLevel(), user.getCoins(), user.getCountry());
    }
}
