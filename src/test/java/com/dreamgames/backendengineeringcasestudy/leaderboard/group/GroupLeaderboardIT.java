package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class GroupLeaderboardIT {

    private static final String LEADERBOARD = "/api/v1/groups/{groupId}/leaderboard";
    private static final long TIMEOUT_SECONDS = 30;
    private static final int RACE_ROUNDS = 10;
    private static final int READERS = 8;
    private static final int READS_PER_READER = 20;
    private static final String NINE = "2026-12-12 09:00:00";
    private static final String TEN = "2026-12-12 10:00:00";

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private GroupLeaderboardService groupLeaderboardService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long tournamentId;
    private int userSequence;

    private record Group(long id, List<User> members) {

        User member(int joinOrder) {
            return members.get(joinOrder - 1);
        }
    }

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        tournamentId = tournamentService.currentTournament().orElseThrow().id();
    }

    @Test
    void ordersByScoreHighestFirst() {
        Group group = groupOf(5);
        setScore(group.member(1), 1, NINE);
        setScore(group.member(2), 5, TEN);
        setScore(group.member(3), 3, NINE);
        setScore(group.member(5), 12, TEN);

        assertThat(leaderboardOf(group).entries())
                .containsExactly(
                        entry(group.member(5), 12),
                        entry(group.member(2), 5),
                        entry(group.member(3), 3),
                        entry(group.member(1), 1),
                        entry(group.member(4), 0));
    }

    @Test
    void equalScoresPutWhoeverReachedTheScoreFirstOnTop() {
        Group group = groupOf(5);
        setScore(group.member(1), 3, TEN);
        setScore(group.member(4), 3, NINE);

        assertThat(orderOf(group))
                .startsWith(group.member(4).getId(), group.member(1).getId());
    }

    @Test
    void equalScoresReachedAtTheSameInstantFollowJoinOrder() {
        Group group = groupOf(5);
        setScore(group.member(5), 3, NINE);
        setScore(group.member(3), 3, NINE);
        setScore(group.member(4), 3, NINE);

        assertThat(orderOf(group))
                .startsWith(
                        group.member(3).getId(),
                        group.member(4).getId(),
                        group.member(5).getId());
    }

    @Test
    void aGroupThatHasJustStartedFollowsJoinOrder() {
        Group group = groupOf(5);

        GroupLeaderboardResponse response = leaderboardOf(group);

        assertThat(response.tournamentId()).isEqualTo(tournamentId);
        assertThat(response.groupId()).isEqualTo(group.id());
        assertThat(response.startedAt()).isEqualTo(FixedClockConfiguration.NOW);
        assertThat(response.entries())
                .containsExactlyElementsOf(
                        group.members().stream().map(member -> entry(member, 0)).toList());
    }

    @Test
    void aWaitingGroupHasNoStartAndOnlyZeroScores() {
        Group group = groupOf(2);

        GroupLeaderboardResponse response = leaderboardOf(group);

        assertThat(response.startedAt()).isNull();
        assertThat(response.entries()).containsExactly(entry(group.member(1), 0), entry(group.member(2), 0));
    }

    @Test
    void theNextReadShowsEveryLevelUp() {
        Group group = groupOf(5);
        User first = group.member(1);
        User fourth = group.member(4);

        levelUp(fourth);
        assertThat(leaderboardOf(group).entries()).startsWith(entry(fourth, 1), entry(first, 0));

        levelUp(first);
        levelUp(first);
        assertThat(leaderboardOf(group).entries()).startsWith(entry(first, 2), entry(fourth, 1));

        levelUp(fourth);
        levelUp(fourth);
        assertThat(leaderboardOf(group).entries()).startsWith(entry(fourth, 3), entry(first, 2));
    }

    @Test
    void listsOnlyTheAskedGroupsMembers() {
        Group group = groupOf(5);
        Group other = groupOf(5);
        setScore(other.member(1), 9, NINE);

        assertThat(other.id()).isNotEqualTo(group.id());
        assertThat(orderOf(group))
                .containsExactlyElementsOf(
                        group.members().stream().map(User::getId).toList());
    }

    @Test
    void readsRacingTheGroupStartNeverMixTwoSnapshots() throws Exception {
        for (int round = 0; round < RACE_ROUNDS; round++) {
            Group group = groupOf(4);
            User fifth = newUser(Country.values()[4]);

            List<GroupLeaderboardResponse> reads =
                    readWhile(group, () -> matchmaker.join(tournamentId, fifth.getId(), fifth.getCountry()));

            assertThat(reads).allSatisfy(read -> assertThat(read.entries()).hasSize(read.startedAt() == null ? 4 : 5));
            assertThat(leaderboardOf(group).startedAt()).isNotNull();
        }
    }

    @Test
    void unknownGroupGetsNotFound() {
        long unknownId = groupOf(1).id() + 1;

        restClient
                .get()
                .uri(LEADERBOARD, unknownId)
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("GROUP_NOT_FOUND");
    }

    private Group groupOf(int size) {
        List<User> members = new ArrayList<>();
        long groupId = 0;
        for (int i = 0; i < size; i++) {
            User member = newUser(Country.values()[i]);
            groupId = matchmaker.join(tournamentId, member.getId(), member.getCountry());
            members.add(member);
        }
        return new Group(groupId, members);
    }

    private User newUser(Country country) {
        userSequence++;
        return userRepository.save(new User("ranked_" + userSequence, 20, 5_000, country));
    }

    private List<GroupLeaderboardResponse> readWhile(Group group, Callable<Long> join) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(READERS + 1);
        try {
            List<Future<List<GroupLeaderboardResponse>>> readers = new ArrayList<>();
            for (int i = 0; i < READERS; i++) {
                readers.add(executor.submit(() -> {
                    start.await();
                    List<GroupLeaderboardResponse> seen = new ArrayList<>();
                    for (int read = 0; read < READS_PER_READER; read++) {
                        seen.add(groupLeaderboardService.leaderboardOf(group.id()));
                    }
                    return seen;
                }));
            }
            Future<Long> joined = executor.submit(() -> {
                start.await();
                return join.call();
            });
            start.countDown();
            List<GroupLeaderboardResponse> reads = new ArrayList<>();
            for (Future<List<GroupLeaderboardResponse>> reader : readers) {
                reads.addAll(reader.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            assertThat(joined.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(group.id());
            return reads;
        } finally {
            executor.shutdownNow();
        }
    }

    private void setScore(User member, int score, String lastScoredAt) {
        jdbcTemplate.update(
                "UPDATE participations SET score = ?, last_scored_at = ? WHERE user_id = ?",
                score,
                lastScoredAt,
                member.getId());
    }

    private void levelUp(User user) {
        restClient
                .post()
                .uri("/api/v1/users/{userId}/level-ups", user.getId())
                .exchange()
                .expectStatus()
                .isOk();
    }

    private GroupLeaderboardResponse leaderboardOf(Group group) {
        return restClient
                .get()
                .uri(LEADERBOARD, group.id())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(GroupLeaderboardResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private List<Long> orderOf(Group group) {
        return leaderboardOf(group).entries().stream()
                .map(GroupLeaderboardEntry::userId)
                .toList();
    }

    private static GroupLeaderboardEntry entry(User user, int score) {
        return new GroupLeaderboardEntry(user.getId(), user.getUsername(), user.getCountry(), score);
    }
}
