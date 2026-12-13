package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupRankService;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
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

@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class MatchmakerIT {

    private static final long TIMEOUT_SECONDS = 30;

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
    void parallelJoinsTenPerCountryFillTenGroups() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            for (Country country : Country.values()) {
                users.add(newUser(country));
            }
        }

        joinInParallel(users);

        assertThat(groupCount()).isEqualTo(10);
        assertGroupInvariants();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM tournament_groups WHERE member_count = 5 AND started_at IS NOT NULL",
                        Integer.class))
                .isEqualTo(10);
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

        assertThat(groupCount()).isEqualTo(7);
        assertGroupInvariants();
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
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(users.size());
        try {
            List<Future<Long>> futures = new ArrayList<>();
            for (User user : users) {
                Callable<Long> call = () -> {
                    start.await();
                    return join(user);
                };
                futures.add(executor.submit(call));
            }
            start.countDown();
            for (Future<Long> future : futures) {
                future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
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
