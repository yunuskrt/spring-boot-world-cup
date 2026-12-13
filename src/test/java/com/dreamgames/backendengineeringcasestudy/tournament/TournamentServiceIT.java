package com.dreamgames.backendengineeringcasestudy.tournament;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.Concurrently;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class TournamentServiceIT {

    private static final int PARALLEL_CALLS = 20;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void clearTournaments() {
        databaseCleaner.clean();
    }

    @Test
    void firstCallCreatesTodaysRowWithUtcWindow() {
        TournamentInfo current = tournamentService.currentTournament().orElseThrow();

        assertThat(current.date()).isEqualTo(TODAY);
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT id, DATE_FORMAT(tournament_date, '%Y-%m-%d') AS day,"
                + " DATE_FORMAT(starts_at, '%Y-%m-%d %H:%i:%s.%f') AS starts,"
                + " DATE_FORMAT(ends_at, '%Y-%m-%d %H:%i:%s.%f') AS ends FROM tournaments");
        assertThat(row)
                .containsEntry("id", current.id())
                .containsEntry("day", "2026-12-12")
                .containsEntry("starts", "2026-12-12 00:00:00.000000")
                .containsEntry("ends", "2026-12-12 20:00:00.000000");
    }

    @Test
    void secondCallReturnsTheSameRow() {
        long first = tournamentService.currentTournament().orElseThrow().id();
        long second = tournamentService.currentTournament().orElseThrow().id();

        assertThat(second).isEqualTo(first);
        assertThat(rowCount()).isEqualTo(1);
    }

    @Test
    void parallelFirstCallsCreateExactlyOneRow() throws Exception {
        Set<Long> ids = new HashSet<>(Concurrently.repeat(
                PARALLEL_CALLS,
                () -> tournamentService.currentTournament().orElseThrow().id()));

        assertThat(rowCount()).isEqualTo(1);
        assertThat(ids).containsExactly(jdbcTemplate.queryForObject("SELECT id FROM tournaments", Long.class));
    }

    @Test
    void refusesToRunInsideATransaction() {
        assertThatThrownBy(
                        () -> transactionTemplate.executeWithoutResult(status -> tournamentService.currentTournament()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private int rowCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tournaments", Integer.class);
    }
}
