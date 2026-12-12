package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UserTest {

    @Test
    void newPlayerStartsAtLevelOneWithFiveThousandCoins() {
        User user = User.newPlayer("player_1", Country.GERMANY);

        assertThat(user.getId()).isNull();
        assertThat(user.getUsername()).isEqualTo("player_1");
        assertThat(user.getLevel()).isEqualTo(1);
        assertThat(user.getCoins()).isEqualTo(5_000);
        assertThat(user.getCountry()).isEqualTo(Country.GERMANY);
    }
}
