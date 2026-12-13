package com.dreamgames.backendengineeringcasestudy.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class BatchInsertTest {

    private static final int ROWS_PER_STATEMENT = 2_000;
    private static final String PREFIX = "INSERT INTO t (n) VALUES ";

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

    @Test
    void noRowsSendsNoStatement() {
        BatchInsert.insert(jdbcTemplate, "t (n)", 0, i -> "(" + i + ")");

        verify(jdbcTemplate, never()).update(anyString());
    }

    @Test
    void oneRowSendsOneStatement() {
        assertThat(statementsFor(1)).containsExactly(PREFIX + "(0)");
    }

    @Test
    void exactlyOneBatchSendsOneStatementWithEveryRow() {
        assertThat(statementsFor(ROWS_PER_STATEMENT)).containsExactly(PREFIX + values(0, ROWS_PER_STATEMENT));
    }

    @Test
    void oneRowPastABatchSendsItInASecondStatement() {
        assertThat(statementsFor(ROWS_PER_STATEMENT + 1))
                .containsExactly(PREFIX + values(0, ROWS_PER_STATEMENT), PREFIX + "(" + ROWS_PER_STATEMENT + ")");
    }

    private List<String> statementsFor(int rows) {
        BatchInsert.insert(jdbcTemplate, "t (n)", rows, i -> "(" + i + ")");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, times((rows + ROWS_PER_STATEMENT - 1) / ROWS_PER_STATEMENT))
                .update(sql.capture());
        return sql.getAllValues();
    }

    private static String values(int from, int to) {
        return IntStream.range(from, to).mapToObj(i -> "(" + i + ")").collect(Collectors.joining(", "));
    }
}
