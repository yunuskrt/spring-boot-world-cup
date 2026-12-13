package com.dreamgames.backendengineeringcasestudy.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.Concurrently;
import com.dreamgames.backendengineeringcasestudy.support.SettableClock;
import com.dreamgames.backendengineeringcasestudy.support.SettableClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, SettableClockConfiguration.class, DatabaseCleaner.class})
class TournamentDayLoadIT {

    private static final long SEED = 14;
    // aligned with Country.values(): uneven, so some groups never fill
    private static final int[] USERS_PER_COUNTRY = {30, 28, 25, 22, 15};
    private static final int REPEATED_ENTRIES = 20;
    private static final int PLAY_LEVEL_UPS = 1_200;
    private static final int PLAY_GROUP_READS = 300;
    private static final int PLAY_COUNTRY_READS = 150;
    private static final int PLAY_RANK_READS = 150;
    private static final int LATE_LEVEL_UPS = 240;
    private static final int RESULT_READS = 200;
    private static final int HELD_BACK_PERCENT = 10;
    private static final int NEVER_CLAIM_PERCENT = 5;

    private static final Instant ENTRIES = Instant.parse("2026-12-12T10:15:30Z");
    private static final Instant PLAY = Instant.parse("2026-12-12T10:20:00Z");
    private static final Instant AFTER_THE_END = Instant.parse("2026-12-12T20:00:30Z");
    private static final Instant RESULTS = Instant.parse("2026-12-12T20:01:00Z");
    private static final Instant NEXT_DAY = Instant.parse("2026-12-13T00:00:05Z");

    private static final long START_COINS = 5_000;
    private static final int START_LEVEL = 20;
    private static final long LEVEL_UP_COINS = 25;
    private static final long ENTRY_FEE = 1_000;
    private static final long FIRST_PLACE_REWARD = 10_000;
    private static final long SECOND_PLACE_REWARD = 5_000;
    private static final Pattern CODE = Pattern.compile("\"code\":\"([A-Z_]+)\"");

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private SettableClock clock;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final Random random = new Random(SEED);
    private final List<Outcome> outcomes = new ArrayList<>();
    private final List<User> users = new ArrayList<>();
    private long dayOne;
    private List<Long> groups;
    private Set<Long> startedMembers;
    private Set<Long> unfilledMembers;
    private Set<Long> heldBack;
    private Set<Long> neverClaim;

    private enum Op {
        ENTER,
        LEVEL_UP,
        CLAIM,
        GROUP_BOARD,
        COUNTRY_BOARD,
        RANK
    }

    private record Outcome(int stage, Op op, long userId, int status, String code) {}

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        clock.set(ENTRIES);
        for (int c = 0; c < USERS_PER_COUNTRY.length; c++) {
            for (int i = 0; i < USERS_PER_COUNTRY[c]; i++) {
                String name = "load_" + c + "_" + i;
                users.add(userRepository.save(new User(name, START_LEVEL, START_COINS, Country.values()[c])));
            }
        }
    }

    @Test
    void aWholeTournamentDayUnderLoadKeepsEveryInvariant() throws Exception {
        enterEveryone();
        play();
        levelUpAfterTheEnd();
        Map<Long, Long> rewards = expectedRewards();
        pickClaimersToHoldBack();
        settleResults();
        enterTheNextDay();

        assertEveryResponseWasAllowed();
        assertCoinsAndLevels(rewards);
        assertGroupsAreWellFormed();
        assertScoresAndCountryTotals();
        assertClaimsAndRefunds();
        assertReEntry();
    }

    // stage 1: every user enters once, some twice more
    private void enterEveryone() throws Exception {
        List<Callable<Outcome>> calls = new ArrayList<>();
        for (User user : users) {
            calls.add(() -> post(1, Op.ENTER, user.getId(), "/api/v1/users/{id}/tournament-entries"));
        }
        for (User user : users.subList(0, REPEATED_ENTRIES)) {
            calls.add(() -> post(1, Op.ENTER, user.getId(), "/api/v1/users/{id}/tournament-entries"));
            calls.add(() -> post(1, Op.ENTER, user.getId(), "/api/v1/users/{id}/tournament-entries"));
        }
        runShuffled(calls);
        dayOne = jdbcTemplate.queryForObject(
                "SELECT id FROM tournaments WHERE tournament_date = '2026-12-12'", Long.class);
        groups = jdbcTemplate.queryForList(
                "SELECT id FROM tournament_groups WHERE tournament_id = ?", Long.class, dayOne);
        startedMembers = membersOf("IS NOT NULL");
        unfilledMembers = membersOf("IS NULL");
        assertThat(startedMembers).isNotEmpty();
        assertThat(unfilledMembers).isNotEmpty();
    }

    // stage 2: level-ups mixed with every kind of read
    private void play() throws Exception {
        clock.set(PLAY);
        List<Callable<Outcome>> calls = new ArrayList<>();
        for (int i = 0; i < PLAY_LEVEL_UPS; i++) {
            long userId = anyUser();
            calls.add(() -> post(2, Op.LEVEL_UP, userId, "/api/v1/users/{id}/level-ups"));
        }
        calls.addAll(reads(2, PLAY_GROUP_READS, PLAY_COUNTRY_READS, PLAY_RANK_READS));
        runShuffled(calls);
    }

    // stage 3: after 20:00 a level-up raises level and coins, never a score
    private void levelUpAfterTheEnd() throws Exception {
        clock.set(AFTER_THE_END);
        List<Callable<Outcome>> calls = new ArrayList<>();
        for (int i = 0; i < LATE_LEVEL_UPS; i++) {
            long userId = anyUser();
            calls.add(() -> post(3, Op.LEVEL_UP, userId, "/api/v1/users/{id}/level-ups"));
        }
        runShuffled(calls);
    }

    // stage 4: claims, some repeated; one level-up per unfilled member pays the refund
    private void settleResults() throws Exception {
        clock.set(RESULTS);
        List<Callable<Outcome>> calls = new ArrayList<>();
        boolean twice = false;
        for (long userId : startedMembers) {
            if (heldBack.contains(userId) || neverClaim.contains(userId)) {
                continue;
            }
            calls.add(() -> post(4, Op.CLAIM, userId, "/api/v1/users/{id}/reward-claims"));
            if (twice) {
                calls.add(() -> post(4, Op.CLAIM, userId, "/api/v1/users/{id}/reward-claims"));
            }
            twice = !twice;
        }
        for (long userId : unfilledMembers) {
            calls.add(() -> post(4, Op.LEVEL_UP, userId, "/api/v1/users/{id}/level-ups"));
        }
        int third = RESULT_READS / 3;
        calls.addAll(reads(4, third, third, RESULT_READS - 2 * third));
        runShuffled(calls);
    }

    // stage 5: everyone enters the next day; the held-back claims race them
    private void enterTheNextDay() throws Exception {
        clock.set(NEXT_DAY);
        List<Callable<Outcome>> calls = new ArrayList<>();
        for (User user : users) {
            calls.add(() -> post(5, Op.ENTER, user.getId(), "/api/v1/users/{id}/tournament-entries"));
        }
        for (long userId : heldBack) {
            calls.add(() -> post(5, Op.CLAIM, userId, "/api/v1/users/{id}/reward-claims"));
        }
        runShuffled(calls);
    }

    private List<Callable<Outcome>> reads(int stage, int groupReads, int countryReads, int rankReads) {
        List<Callable<Outcome>> calls = new ArrayList<>();
        for (int i = 0; i < groupReads; i++) {
            long groupId = groups.get(random.nextInt(groups.size()));
            calls.add(() -> get(stage, Op.GROUP_BOARD, 0, "/api/v1/groups/{id}/leaderboard", groupId));
        }
        for (int i = 0; i < countryReads; i++) {
            calls.add(() -> get(stage, Op.COUNTRY_BOARD, 0, "/api/v1/tournaments/{id}/country-leaderboard", dayOne));
        }
        for (int i = 0; i < rankReads; i++) {
            long userId = anyUser();
            calls.add(
                    () -> get(stage, Op.RANK, userId, "/api/v1/users/{userId}/tournaments/{id}/rank", userId, dayOne));
        }
        return calls;
    }

    private void assertEveryResponseWasAllowed() {
        for (Outcome outcome : outcomes) {
            assertThat(allowed(outcome)).as("%s", outcome).isTrue();
        }
    }

    private static boolean allowed(Outcome outcome) {
        String answer = outcome.status() + (outcome.code() == null ? "" : " " + outcome.code());
        return switch (outcome.op()) {
            case ENTER ->
                outcome.stage() == 1
                        ? Set.of("201", "409 ALREADY_ENTERED").contains(answer)
                        : Set.of("201", "409 UNCLAIMED_REWARD").contains(answer);
            case CLAIM ->
                outcome.stage() == 4
                        ? Set.of("200", "409 REWARD_ALREADY_CLAIMED").contains(answer)
                        : answer.equals("200");
            case RANK -> Set.of("200", "409 GROUP_NOT_STARTED").contains(answer);
            case LEVEL_UP, GROUP_BOARD, COUNTRY_BOARD -> answer.equals("200");
        };
    }

    private void assertCoinsAndLevels(Map<Long, Long> rewards) {
        for (User user : users) {
            long id = user.getId();
            long levelUps = count(id, Op.LEVEL_UP, 200);
            long charged = count(id, Op.ENTER, 201);
            long refunds = unfilledMembers.contains(id) ? 1 : 0;
            long paid = count(id, Op.CLAIM, 200) * rewards.getOrDefault(id, 0L);
            User now = userRepository.findById(id).orElseThrow();
            assertThat(now.getLevel()).as("level of %d", id).isEqualTo(START_LEVEL + levelUps);
            assertThat(now.getCoins())
                    .as("coins of %d", id)
                    .isEqualTo(
                            START_COINS + LEVEL_UP_COINS * levelUps - ENTRY_FEE * charged + ENTRY_FEE * refunds + paid);
        }
    }

    private void assertGroupsAreWellFormed() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT g.id, g.member_count,"
                + " g.started_at IS NOT NULL AS started, COUNT(p.id) AS members,"
                + " COUNT(DISTINCT p.country) AS countries FROM tournament_groups g"
                + " LEFT JOIN participations p ON p.group_id = g.id GROUP BY g.id, g.member_count, g.started_at");
        for (Map<String, Object> row : rows) {
            long members = ((Number) row.get("members")).longValue();
            assertThat(members).as("group %s", row).isBetween(1L, 5L);
            assertThat(((Number) row.get("countries")).longValue())
                    .as("group %s", row)
                    .isEqualTo(members);
            assertThat(((Number) row.get("member_count")).longValue())
                    .as("group %s", row)
                    .isEqualTo(members);
            assertThat(((Number) row.get("started")).intValue() == 1)
                    .as("group %s", row)
                    .isEqualTo(members == 5);
        }
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM (SELECT tournament_id, user_id FROM participations"
                                + " GROUP BY tournament_id, user_id HAVING COUNT(*) > 1) duplicates",
                        Integer.class))
                .isZero();
        for (User user : users.subList(0, REPEATED_ENTRIES)) {
            assertThat(countAt(1, user.getId(), Op.ENTER, 201)).isEqualTo(1);
        }
    }

    // a group started in stage 1, so every stage-2 level-up of a member scored
    private void assertScoresAndCountryTotals() {
        for (Map<String, Object> row : dayOneRows()) {
            long userId = ((Number) row.get("user_id")).longValue();
            long expected = startedMembers.contains(userId) ? countAt(2, userId, Op.LEVEL_UP, 200) : 0;
            assertThat(((Number) row.get("score")).longValue())
                    .as("score of %d", userId)
                    .isEqualTo(expected);
        }
        Map<String, Long> fromMembers = totals("SELECT p.country, SUM(p.score) FROM participations p"
                + " JOIN tournament_groups g ON g.id = p.group_id"
                + " WHERE p.tournament_id = ? AND g.started_at IS NOT NULL GROUP BY p.country");
        Map<String, Long> fromCounters =
                totals("SELECT country, SUM(score) FROM country_scores WHERE tournament_id = ? GROUP BY country");
        assertThat(fromCounters).isEqualTo(fromMembers);
    }

    private void assertClaimsAndRefunds() {
        for (Map<String, Object> row : dayOneRows()) {
            long userId = ((Number) row.get("user_id")).longValue();
            boolean started = startedMembers.contains(userId);
            boolean claims = started && !neverClaim.contains(userId);
            assertThat(((Number) row.get("claimed")).intValue() == 1)
                    .as("claimed %d", userId)
                    .isEqualTo(claims);
            assertThat(((Number) row.get("refunded")).intValue() == 1)
                    .as("refunded %d", userId)
                    .isEqualTo(!started);
            assertThat(count(userId, Op.CLAIM, 200))
                    .as("claims paid to %d", userId)
                    .isEqualTo(claims ? 1 : 0);
        }
    }

    // a never-claimer is always refused; a held-back one only if it lost the race
    private void assertReEntry() {
        long dayTwo = jdbcTemplate.queryForObject(
                "SELECT id FROM tournaments WHERE tournament_date = '2026-12-13'", Long.class);
        Set<Long> enteredDayTwo = new HashSet<>(jdbcTemplate.queryForList(
                "SELECT user_id FROM participations WHERE tournament_id = ?", Long.class, dayTwo));
        for (User user : users) {
            long id = user.getId();
            boolean entered = countAt(5, id, Op.ENTER, 201) == 1;
            assertThat(enteredDayTwo.contains(id)).as("day two entry of %d", id).isEqualTo(entered);
            if (neverClaim.contains(id)) {
                assertThat(outcomes)
                        .as("%d never claimed", id)
                        .anyMatch(o -> o.stage() == 5
                                && o.userId() == id
                                && o.op() == Op.ENTER
                                && "UNCLAIMED_REWARD".equals(o.code()));
                assertThat(entered).as("%d never claimed", id).isFalse();
            } else if (!heldBack.contains(id)) {
                assertThat(entered).as("%d had nothing left to claim", id).isTrue();
            }
        }
    }

    private Map<Long, Long> expectedRewards() {
        Map<Long, Long> rewards = new HashMap<>();
        long lastGroup = -1;
        int rank = 0;
        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT p.user_id, p.group_id"
                        + " FROM participations p JOIN tournament_groups g ON g.id = p.group_id"
                        + " WHERE p.tournament_id = ? AND g.started_at IS NOT NULL"
                        + " ORDER BY p.group_id, p.score DESC, p.last_scored_at, p.id",
                dayOne)) {
            long groupId = ((Number) row.get("group_id")).longValue();
            rank = groupId == lastGroup ? rank + 1 : 1;
            lastGroup = groupId;
            long reward = rank == 1 ? FIRST_PLACE_REWARD : rank == 2 ? SECOND_PLACE_REWARD : 0;
            rewards.put(((Number) row.get("user_id")).longValue(), reward);
        }
        return rewards;
    }

    // held back: claim in stage 5, racing their entry; never: don't claim at all
    private void pickClaimersToHoldBack() {
        List<Long> members = new ArrayList<>(startedMembers);
        Collections.sort(members);
        Collections.shuffle(members, random);
        int held = members.size() * HELD_BACK_PERCENT / 100;
        int never = Math.max(1, members.size() * NEVER_CLAIM_PERCENT / 100);
        heldBack = new HashSet<>(members.subList(0, held));
        neverClaim = new HashSet<>(members.subList(held, held + never));
    }

    private Set<Long> membersOf(String startedCondition) {
        return new HashSet<>(jdbcTemplate.queryForList(
                "SELECT p.user_id FROM participations p JOIN tournament_groups g ON g.id = p.group_id"
                        + " WHERE p.tournament_id = ? AND g.started_at " + startedCondition,
                Long.class,
                dayOne));
    }

    private List<Map<String, Object>> dayOneRows() {
        return jdbcTemplate.queryForList(
                "SELECT user_id, score, reward_claimed_at IS NOT NULL AS claimed,"
                        + " refunded_at IS NOT NULL AS refunded FROM participations WHERE tournament_id = ?",
                dayOne);
    }

    private Map<String, Long> totals(String sql) {
        Map<String, Long> totals = new HashMap<>();
        for (Country country : Country.values()) {
            totals.put(country.name(), 0L);
        }
        RowCallbackHandler add = rs -> totals.put(rs.getString(1), rs.getLong(2));
        jdbcTemplate.query(sql, add, dayOne);
        return totals;
    }

    private void runShuffled(List<Callable<Outcome>> calls) throws Exception {
        Collections.shuffle(calls, random);
        outcomes.addAll(Concurrently.run(calls));
    }

    private long anyUser() {
        return users.get(random.nextInt(users.size())).getId();
    }

    private long count(long userId, Op op, int status) {
        return outcomes.stream()
                .filter(o -> o.userId() == userId && o.op() == op && o.status() == status)
                .count();
    }

    private long countAt(int stage, long userId, Op op, int status) {
        return outcomes.stream()
                .filter(o -> o.stage() == stage && o.userId() == userId && o.op() == op && o.status() == status)
                .count();
    }

    private Outcome post(int stage, Op op, long userId, String uri) {
        return outcome(stage, op, userId, restClient.post().uri(uri, userId).exchange());
    }

    private Outcome get(int stage, Op op, long userId, String uri, Object... variables) {
        return outcome(stage, op, userId, restClient.get().uri(uri, variables).exchange());
    }

    private static Outcome outcome(int stage, Op op, long userId, RestTestClient.ResponseSpec response) {
        EntityExchangeResult<String> result = response.expectBody(String.class).returnResult();
        String body = result.getResponseBody();
        Matcher code = CODE.matcher(body == null ? "" : body);
        return new Outcome(stage, op, userId, result.getStatus().value(), code.find() ? code.group(1) : null);
    }
}
