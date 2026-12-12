package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class CountryTest {

    private static final int DRAWS = 1_000;

    @Test
    void randomPicksEveryCountryAndNothingElse() {
        RandomGenerator random = new Random(42);
        Set<Country> picked = EnumSet.noneOf(Country.class);

        for (int i = 0; i < DRAWS; i++) {
            picked.add(Country.random(random));
        }

        assertThat(picked).containsExactlyInAnyOrder(Country.values());
    }

    @Test
    void randomIsReproducibleWithTheSameSeed() {
        assertThat(Country.random(new Random(7))).isEqualTo(Country.random(new Random(7)));
    }
}
