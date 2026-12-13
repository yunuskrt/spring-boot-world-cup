package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupRankService;
import com.dreamgames.backendengineeringcasestudy.support.Concurrently;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class MatchmakerIT {

    private static final long HOLD_SECONDS = 30;
    private static final int LANES = 8;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private GroupRankService groupRankService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private long tournamentId;
    private int userSequence;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        tournamentId = tournamentService.currentTournament().orElseThrow().id();
    }

    @Test
    void firstJoinOpensAGroupThatHasNotStarted() {
        long groupId = join(newUser(Country.TURKEY));

        Map<String, Object> group = group(groupId);
        assertThat(group).containsEntry("member_count", 1);
        assertThat(group.get("started_at")).isNull();
    }

    @Test
    void fiveCountriesShareOneGroupThatStartsWithTheFifthJoin() {
        List<Long> groupIds = new ArrayList<>();
        for (Country country : Country.values()) {
            groupIds.add(join(newUser(country)));
        }

        assertThat(groupIds).containsOnly(groupIds.get(0));
        Map<String, Object> group = group(groupIds.get(0));
        assertThat(group).containsEntry("member_count", 5);
        assertThat(group).containsEntry("started_at", "2026-12-12 10:15:30.000000");
    }

    @Test
    void twoUsersFromOneCountryGetDifferentGroups() {
        long first = join(newUser(Country.FRANCE));
        long second = join(newUser(Country.FRANCE));

        assertThat(second).isNotEqualTo(first);
    }

    @Test
    void parallelJoinsTenPerCountryFillEveryLaneOldestFirst() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            for (Country country : Country.values()) {
                users.add(newUser(country));
            }
        }

        joinInParallel(users);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM participations", Integer.class))
                .isEqualTo(50);
        assertGroupInvariants();
        assertOldestFirstInEveryLane();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM tournament_groups WHERE (member_count = 5) <> (started_at IS NOT NULL)",
                        Integer.class))
                .isZero();
    }

    @Test
    void parallelJoinsFromOneCountryGetOneGroupEach() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            users.add(newUser(Country.GERMANY));
        }

        joinInParallel(users);

        assertThat(groupCount()).isEqualTo(10);
        assertGroupInvariants();
    }

    @Test
    void parallelUnevenJoinsNeverPutTwoOfOneCountryInAGroup() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            users.add(newUser(Country.TURKEY));
        }
        for (int i = 0; i < 3; i++) {
            users.add(newUser(Country.FRANCE));
        }

        joinInParallel(users);

        assertThat(groupCount()).isGreaterThanOrEqualTo(7);
        assertGroupInvariants();
        assertOldestFirstInEveryLane();
    }

    @Test
    void aJoinSkipsALaneAnotherEntryHolds() throws Exception {
        User french = newUser(Country.FRANCE);

        try (LaneHolder held = holdLane(Country.FRANCE, 0)) {
            long groupId = join(french);

            assertThat(laneOf(groupId)).isEqualTo(1);
        }
    }

    @Test
    void aGroupLeftInAHigherLaneFillsBeforeANewOneOpens() throws Exception {
        long frenchGroup;
        try (LaneHolder held = holdLane(Country.FRANCE, 0)) {
            frenchGroup = join(newUser(Country.FRANCE));
        }

        long turkishGroup = join(newUser(Country.TURKEY));

        assertThat(laneOf(frenchGroup)).isEqualTo(1);
        assertThat(turkishGroup).isEqualTo(frenchGroup);
        assertThat(groupCount()).isEqualTo(1);
    }

    @Test
    void theDumpSeedsEightLanesForEveryCountryAndNewGroups() {
        List<String> names = new ArrayList<>();
        for (Country country : Country.values()) {
            names.add(country.name());
        }
        names.add("NEW_GROUP");

        for (String name : names) {
            assertThat(jdbcTemplate.queryForList(
                            "SELECT lane FROM matchmaking_locks WHERE name = ? ORDER BY lane", Integer.class, name))
                    .as(name)
                    .containsExactlyElementsOf(IntStream.range(0, LANES).boxed().toList());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matchmaking_locks", Integer.class))
                .isEqualTo(names.size() * LANES);
    }

    @Test
    void sequentialJoinsStayInTheFirstLane() {
        for (Country country : Country.values()) {
            join(newUser(country));
        }
        join(newUser(Country.TURKEY));

        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT lane FROM tournament_groups", Integer.class))
                .containsExactly(0);
    }

    @Test
    void aGroupFilledAtTheTournamentsEndNeverStarts() {
        long ended = tournamentEndingAt("2026-12-10", "2026-12-12 10:15:30");
        List<User> members = new ArrayList<>();
        long groupId = fillGroup(ended, members);

        assertThat(group(groupId)).containsEntry("member_count", 5);
        assertThat(group(groupId).get("started_at")).isNull();
        assertThatThrownBy(() -> groupRankService.rankOf(members.get(4).getId(), ended))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GROUP_NOT_STARTED));
    }

    @Test
    void aGroupFilledJustBeforeTheTournamentsEndStarts() {
        long ending = tournamentEndingAt("2026-12-10", "2026-12-12 10:15:30.000001");
        List<User> members = new ArrayList<>();
        long groupId = fillGroup(ending, members);

        assertThat(group(groupId)).containsEntry("started_at", "2026-12-12 10:15:30.000000");
        assertThat(groupRankService.rankOf(members.get(4).getId(), ending).rank())
                .isEqualTo(5);
    }

    private long tournamentEndingAt(String date, String endsAt) {
        jdbcTemplate.update(
                "INSERT INTO tournaments (tournament_date, starts_at, ends_at) VALUES (?, ?, ?)",
                date,
                date + " 00:00:00",
                endsAt);
        return jdbcTemplate.queryForObject("SELECT id FROM tournaments WHERE tournament_date = ?", Long.class, date);
    }

    private long fillGroup(long tournament, List<User> members) {
        long groupId = 0;
        for (Country country : Country.values()) {
            User member = newUser(country);
            groupId = matchmaker.join(tournament, member.getId(), country);
            members.add(member);
        }
        return groupId;
    }

    private long join(User user) {
        return matchmaker.join(tournamentId, user.getId(), user.getCountry());
    }

    private void joinInParallel(List<User> users) throws Exception {
        Concurrently.run(
                users.stream().<Callable<Long>>map(user -> () -> join(user)).toList());
    }

    private void assertGroupInvariants() {
        List<Map<String, Object>> groups = jdbcTemplate.queryForList(
                "SELECT g.id, g.member_count, COUNT(p.id) AS members, COUNT(DISTINCT p.country) AS countries"
                        + " FROM tournament_groups g LEFT JOIN participations p ON p.group_id = g.id"
                        + " GROUP BY g.id, g.member_count");
        for (Map<String, Object> group : groups) {
            long members = ((Number) group.get("members")).longValue();
            assertThat(((Number) group.get("member_count")).longValue()).isEqualTo(members);
            assertThat(((Number) group.get("countries")).longValue()).isEqualTo(members);
            assertThat(members).isBetween(1L, (long) TournamentGroup.SIZE);
        }
    }

    // in a lane, the groups holding a country are the oldest ones, unbroken
    private void assertOldestFirstInEveryLane() {
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList("SELECT g.lane, g.id, p.country FROM tournament_groups g"
                        + " LEFT JOIN participations p ON p.group_id = g.id ORDER BY g.lane, g.id");
        Map<Integer, Map<Long, Set<String>>> lanes = new TreeMap<>();
        for (Map<String, Object> row : rows) {
            lanes.computeIfAbsent(((Number) row.get("lane")).intValue(), lane -> new TreeMap<>())
                    .computeIfAbsent(((Number) row.get("id")).longValue(), id -> new HashSet<>())
                    .add((String) row.get("country"));
        }
        for (Map<Long, Set<String>> groups : lanes.values()) {
            for (Country country : Country.values()) {
                boolean gapSeen = false;
                for (Map.Entry<Long, Set<String>> group : groups.entrySet()) {
                    boolean has = group.getValue().contains(country.name());
                    assertThat(has && gapSeen)
                            .as("%s in group %d after an older group without it", country, group.getKey())
                            .isFalse();
                    gapSeen |= !has;
                }
            }
        }
    }

    private interface LaneHolder extends AutoCloseable {
        @Override
        void close() throws Exception;
    }

    // another transaction takes the lane's lock row and keeps it until closed
    private LaneHolder holdLane(Country country, int lane) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.queryForObject(
                    "SELECT lane FROM matchmaking_locks WHERE name = ? AND lane = ? FOR UPDATE",
                    Integer.class,
                    country.name(),
                    lane);
            locked.countDown();
            try {
                release.await(HOLD_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(locked.await(HOLD_SECONDS, TimeUnit.SECONDS)).isTrue();
        return () -> {
            release.countDown();
            holder.get(HOLD_SECONDS, TimeUnit.SECONDS);
            executor.shutdownNow();
        };
    }

    private int laneOf(long groupId) {
        return jdbcTemplate.queryForObject("SELECT lane FROM tournament_groups WHERE id = ?", Integer.class, groupId);
    }

    private Map<String, Object> group(long groupId) {
        return jdbcTemplate.queryForMap(
                "SELECT member_count, DATE_FORMAT(started_at, '%Y-%m-%d %H:%i:%s.%f') AS started_at"
                        + " FROM tournament_groups WHERE id = ?",
                groupId);
    }

    private int groupCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tournament_groups", Integer.class);
    }

    private User newUser(Country country) {
        userSequence++;
        return userRepository.save(new User("player_" + userSequence, 20, 5_000, country));
    }
}
