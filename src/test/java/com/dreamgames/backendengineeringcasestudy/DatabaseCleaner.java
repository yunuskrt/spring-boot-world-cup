package com.dreamgames.backendengineeringcasestudy;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;

@TestComponent
public class DatabaseCleaner {

    private static final String[] TABLES_CHILD_FIRST = {
        "country_scores", "participations", "tournament_groups", "tournaments", "users"
    };

    private final JdbcTemplate jdbcTemplate;

    public DatabaseCleaner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void clean() {
        for (String table : TABLES_CHILD_FIRST) {
            jdbcTemplate.update("DELETE FROM " + table);
        }
    }
}
