package com.dreamgames.backendengineeringcasestudy.support;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import org.springframework.jdbc.core.JdbcTemplate;

// multi-row INSERTs, so seeding thousands of rows takes seconds
public final class BatchInsert {

    private static final int ROWS_PER_STATEMENT = 2_000;

    private BatchInsert() {}

    public static void insert(JdbcTemplate jdbcTemplate, String into, int rows, IntFunction<String> row) {
        for (int start = 0; start < rows; start += ROWS_PER_STATEMENT) {
            List<String> values = new ArrayList<>();
            for (int i = start; i < Math.min(rows, start + ROWS_PER_STATEMENT); i++) {
                values.add(row.apply(i));
            }
            jdbcTemplate.update("INSERT INTO " + into + " VALUES " + String.join(", ", values));
        }
    }
}
