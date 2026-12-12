package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.tournament.entry.TournamentEntryService;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import com.dreamgames.backendengineeringcasestudy.user.UserService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;

@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class TournamentScoringIT {

    private static final long TIMEOUT_SECONDS = 30;
    private static final String CLOCK_AS_DATETIME = "2026-12-12 10:15:30.000000";

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private TournamentEntryService tournamentEntryService;

    @Autowired
    private UserService userService;

    @Autowired
    private TournamentScorer tournamentScorer;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private int userSequence;

    private record StartedGroup(User member, long groupId) {}

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        tournamentService.currentTournament().orElseThrow();
    }

    @Test
    void levelUpsOfAUserWhoNeverEnteredOnlyRaiseLevelAndCoins() {
        User user = newUser(Country.FRANCE);
        StartedGroup group = startedGroupOfFive(Country.TURKEY);

        levelUp(user, 3);

        assertThat(levelAndCoins(user)).containsExactly(23, 5_075L);
        assertThat(scoresOf(group)).containsOnly(0);
    }

    @Test
    void membersOfAWaitingGroupDoNotScore() {
        User member = enteredUser(Country.GERMANY);
        enteredUser(Country.FRANCE);

        levelUp(member, 3);

        assertThat(participationOf(member)).containsEntry("score", 0).containsEntry("last_scored_at", null);
        assertThat(levelAndCoins(member)).containsExactly(23, 4_075L);
    }

    @Test
    void membersOfAStartedGroupScoreOnePointPerLevelUp() {
        User member = startedGroupOfFive(Country.UNITED_KINGDOM).member();

        levelUp(member, 3);

        assertThat(participationOf(member))
                .containsEntry("score", 3)
                .containsEntry("last_scored_at", CLOCK_AS_DATETIME);
    }

    @Test
    void yesterdaysParticipationNeverScores() {
        User user = newUser(Country.TURKEY);
        long yesterday = insertYesterdaysStartedParticipation(user);

        levelUp(user, 2);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT score FROM participations WHERE id = ?", Integer.class, yesterday))
                .isZero();
    }

    @Test
    void scoringOutsideALevelUpTransactionIsRefused() {
        User member = startedGroupOfFive(Country.GERMANY).member();

        assertThatThrownBy(() -> tournamentScorer.recordLevelUp(member.getId(), member.getLevel() + 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(participationOf(member)).containsEntry("score", 0);
    }

    @Test
    void parallelLevelUpsInAStartedGroupLoseNoPoint() throws Exception {
        User member = startedGroupOfFive(Country.FRANCE).member();
        List<Callable<Object>> calls = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            calls.add(() -> userService.levelUp(member.getId()));
        }

        runInParallel(calls);

        assertThat(levelAndCoins(member)).containsExactly(70, 4_000L + 1_250L);
        assertThat(participationOf(member)).containsEntry("score", 50);
    }

    @Test
    void levelUpsRacingTheGroupStartAreCountedOrNotButNeverHalfApplied() throws Exception {
        User member = enteredUser(Country.TURKEY);
        enteredUser(Country.UNITED_STATES);
        enteredUser(Country.UNITED_KINGDOM);
        enteredUser(Country.FRANCE);
        User fifth = newUser(Country.GERMANY);
        List<Callable<Object>> calls = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            calls.add(() -> userService.levelUp(member.getId()));
        }
        calls.add(() -> tournamentEntryService.enter(fifth.getId()));

        runInParallel(calls);

        assertThat(levelAndCoins(member)).containsExactly(40, 4_000L + 500L);
        Map<String, Object> participation = participationOf(member);
        int score = (Integer) participation.get("score");
        assertThat(score).isBetween(0, 20);
        assertThat(participation.get("last_scored_at") == null).isEqualTo(score == 0);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM tournament_groups WHERE started_at IS NOT NULL", Integer.class))
                .isEqualTo(1);
    }

    private StartedGroup startedGroupOfFive(Country memberCountry) {
        User member = enteredUser(memberCountry);
        long groupId = groupIdOf(member);
        for (Country country : Country.values()) {
            if (country != memberCountry) {
                enteredUser(country);
            }
        }
        return new StartedGroup(member, groupId);
    }

    private User enteredUser(Country country) {
        User user = newUser(country);
        tournamentEntryService.enter(user.getId());
        return user;
    }

    private User newUser(Country country) {
        userSequence++;
        return userRepository.save(new User("scorer_" + userSequence, 20, 5_000, country));
    }

    private void levelUp(User user, int times) {
        for (int i = 0; i < times; i++) {
            userService.levelUp(user.getId());
        }
    }

    private void runInParallel(List<Callable<Object>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> call : calls) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            for (Future<Object> future : futures) {
                future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private long insertYesterdaysStartedParticipation(User user) {
        jdbcTemplate.update("INSERT INTO tournaments (tournament_date, starts_at, ends_at)"
                + " VALUES ('2026-12-11', '2026-12-11 00:00:00', '2026-12-11 20:00:00')");
        long tournamentId = jdbcTemplate.queryForObject(
                "SELECT id FROM tournaments WHERE tournament_date = '2026-12-11'", Long.class);
        jdbcTemplate.update(
                "INSERT INTO tournament_groups (tournament_id, member_count, started_at)"
                        + " VALUES (?, 5, '2026-12-11 09:00:00')",
                tournamentId);
        long groupId = jdbcTemplate.queryForObject(
                "SELECT id FROM tournament_groups WHERE tournament_id = ?", Long.class, tournamentId);
        jdbcTemplate.update(
                "INSERT INTO participations (tournament_id, group_id, user_id, country) VALUES (?, ?, ?, ?)",
                tournamentId,
                groupId,
                user.getId(),
                user.getCountry().name());
        return jdbcTemplate.queryForObject("SELECT id FROM participations WHERE group_id = ?", Long.class, groupId);
    }

    private long groupIdOf(User user) {
        return jdbcTemplate.queryForObject(
                "SELECT group_id FROM participations WHERE user_id = ?", Long.class, user.getId());
    }

    private Map<String, Object> participationOf(User user) {
        return jdbcTemplate.queryForMap(
                "SELECT score, DATE_FORMAT(last_scored_at, '%Y-%m-%d %H:%i:%s.%f') AS last_scored_at"
                        + " FROM participations WHERE user_id = ?",
                user.getId());
    }

    private List<Integer> scoresOf(StartedGroup group) {
        return jdbcTemplate.queryForList(
                "SELECT score FROM participations WHERE group_id = ?", Integer.class, group.groupId());
    }

    private List<Object> levelAndCoins(User user) {
        User stored = userRepository.findById(user.getId()).orElseThrow();
        return List.of(stored.getLevel(), stored.getCoins());
    }
}
