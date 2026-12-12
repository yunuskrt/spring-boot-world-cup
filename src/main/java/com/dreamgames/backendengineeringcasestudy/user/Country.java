package com.dreamgames.backendengineeringcasestudy.user;

import java.util.List;
import java.util.random.RandomGenerator;

public enum Country {
    TURKEY,
    UNITED_STATES,
    UNITED_KINGDOM,
    FRANCE,
    GERMANY;

    private static final List<Country> ALL = List.of(values());

    public static Country random(RandomGenerator random) {
        return ALL.get(random.nextInt(ALL.size()));
    }
}
