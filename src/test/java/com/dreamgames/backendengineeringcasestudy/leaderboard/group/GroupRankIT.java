package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.tournament.Tournament;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentSchedule;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, DatabaseCleaner.class})
class GroupRankIT {

    private static final String RANK = "/api/v1/users/{userId}/tournaments/{tournamentId}/rank";
    private static final String NINE = "09:00:00";
    private static final String TEN = "10:00:00";

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private RestTestClient restClient;

    @Autowired
    private TournamentService tournamentService;

    @Autowired
    private TournamentRepository tournamentRepository;

    @Autowired
    private Matchmaker matchmaker;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long today;
    private long yesterday;
    private List<User> users;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        today = tournamentService.currentTournament().orElseThrow().id();
        yesterday = tournamentRepository
                .save(Tournament.forDate(
                        TournamentSchedule.dateOf(FixedClockConfiguration.NOW).minusDays(1)))
                .getId();
        users = new ArrayList<>();
        for (Country country : Country.values()) {
            users.add(userRepository.save(new User("ranked_" + country.ordinal(), 20, 5_000, country)));
        }
    }

    @Test
    void everyMembersRankIsTheirLeaderboardPosition() {
        long groupId = join(today, 5);
        setScore(today, user(1), 2, TEN);
        setScore(today, user(2), 4, TEN);
        setScore(today, user(4), 4, NINE);
        setScore(today, user(5), 2, TEN);

        List<GroupLeaderboardEntry> entries = leaderboardOf(groupId);

        assertThat(entries)
                .extracting(GroupLeaderboardEntry::userId)
                .containsExactly(user(4).getId(), user(2).getId(), user(1).getId(), user(5).getId(), user(3).getId());
        for (int i = 0; i < entries.size(); i++) {
            GroupLeaderboardEntry entry = entries.get(i);
            assertThat(rankOf(entry.userId(), today))
                    .isEqualTo(new GroupRankResponse(entry.userId(), today, groupId, i + 1, entry.score()));
        }
    }

    @Test
    void theNextReadShowsAnOvertake() {
        long groupId = join(today, 5);
        levelUp(user(1));
        assertThat(rankOf(user(1).getId(), today)).isEqualTo(response(user(1), today, groupId, 1, 1));
        assertThat(rankOf(user(5).getId(), today)).isEqualTo(response(user(5), today, groupId, 5, 0));

        levelUp(user(5));
        levelUp(user(5));

        assertThat(rankOf(user(5).getId(), today)).isEqualTo(response(user(5), today, groupId, 1, 2));
        assertThat(rankOf(user(1).getId(), today)).isEqualTo(response(user(1), today, groupId, 2, 1));
    }

    @Test
    void aPastTournamentKeepsItsOwnRank() {
        long pastGroup = join(yesterday, 5);
        startedDuringItsTournament(pastGroup);
        setScore(yesterday, user(1), 1, NINE);
        setScore(yesterday, user(2), 8, NINE);
        setScore(yesterday, user(3), 5, NINE);
        long currentGroup = join(today, 5);

        levelUp(user(1));

        assertThat(rankOf(user(1).getId(), yesterday)).isEqualTo(response(user(1), yesterday, pastGroup, 3, 1));
        assertThat(rankOf(user(1).getId(), today)).isEqualTo(response(user(1), today, currentGroup, 1, 1));
        assertThat(rankOf(user(2).getId(), yesterday)).isEqualTo(response(user(2), yesterday, pastGroup, 1, 8));
        assertThat(rankOf(user(2).getId(), today)).isEqualTo(response(user(2), today, currentGroup, 2, 0));
    }

    @Test
    void aGroupThatNeverBeganHasNoRanksTodayOrInThePast() {
        join(yesterday, 4);
        join(today, 1);

        assertRejected(user(1).getId(), yesterday, HttpStatus.CONFLICT, "GROUP_NOT_STARTED");
        assertRejected(user(1).getId(), today, HttpStatus.CONFLICT, "GROUP_NOT_STARTED");
    }

    @Test
    void theFifthMemberGivesTheGroupItsRanks() {
        join(today, 4);
        assertRejected(user(4).getId(), today, HttpStatus.CONFLICT, "GROUP_NOT_STARTED");

        long groupId = matchmaker.join(today, user(5).getId(), user(5).getCountry());

        assertThat(rankOf(user(4).getId(), today)).isEqualTo(response(user(4), today, groupId, 4, 0));
    }

    @Test
    void missingPartsGetTheirOwnNotFound() {
        join(today, 4);
        long unknownUser = user(5).getId() + 1;
        long unknownTournament = yesterday + 1;

        assertRejected(user(5).getId(), today, HttpStatus.NOT_FOUND, "PARTICIPATION_NOT_FOUND");
        assertRejected(user(1).getId(), yesterday, HttpStatus.NOT_FOUND, "PARTICIPATION_NOT_FOUND");
        assertRejected(user(1).getId(), unknownTournament, HttpStatus.NOT_FOUND, "TOURNAMENT_NOT_FOUND");
        assertRejected(unknownUser, today, HttpStatus.NOT_FOUND, "USER_NOT_FOUND");
        assertRejected(unknownUser, unknownTournament, HttpStatus.NOT_FOUND, "USER_NOT_FOUND");
    }

    private User user(int joinOrder) {
        return users.get(joinOrder - 1);
    }

    private long join(long tournamentId, int members) {
        long groupId = 0;
        for (User member : users.subList(0, members)) {
            groupId = matchmaker.join(tournamentId, member.getId(), member.getCountry());
        }
        return groupId;
    }

    // filled today, after yesterday's end, so the group needs a past start
    private void startedDuringItsTournament(long groupId) {
        jdbcTemplate.update(
                "UPDATE tournament_groups g JOIN tournaments t ON t.id = g.tournament_id"
                        + " SET g.started_at = TIMESTAMP(t.tournament_date, '08:00:00') WHERE g.id = ?",
                groupId);
    }

    private void setScore(long tournamentId, User member, int score, String time) {
        jdbcTemplate.update(
                "UPDATE participations p JOIN tournaments t ON t.id = p.tournament_id"
                        + " SET p.score = ?, p.last_scored_at = TIMESTAMP(t.tournament_date, ?)"
                        + " WHERE p.tournament_id = ? AND p.user_id = ?",
                score,
                time,
                tournamentId,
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

    private GroupRankResponse rankOf(long userId, long tournamentId) {
        return restClient
                .get()
                .uri(RANK, userId, tournamentId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(GroupRankResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private void assertRejected(long userId, long tournamentId, HttpStatus status, String code) {
        restClient
                .get()
                .uri(RANK, userId, tournamentId)
                .exchange()
                .expectStatus()
                .isEqualTo(status)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo(code);
    }

    private List<GroupLeaderboardEntry> leaderboardOf(long groupId) {
        return restClient
                .get()
                .uri("/api/v1/groups/{groupId}/leaderboard", groupId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(GroupLeaderboardResponse.class)
                .returnResult()
                .getResponseBody()
                .entries();
    }

    private static GroupRankResponse response(User user, long tournamentId, long groupId, int rank, int score) {
        return new GroupRankResponse(user.getId(), tournamentId, groupId, rank, score);
    }
}
