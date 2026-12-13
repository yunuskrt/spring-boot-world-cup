package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Participation;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GroupRankServiceTest {

    private static final long USER_ID = 42L;
    private static final long TOURNAMENT_ID = 7L;
    private static final long GROUP_ID = 3L;
    private static final Instant STARTED_AT = Instant.parse("2026-12-12T09:00:00Z");

    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final GroupLeaderboardService groupLeaderboardService = mock(GroupLeaderboardService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final TournamentRepository tournamentRepository = mock(TournamentRepository.class);
    private final GroupRankService service = new GroupRankService(
            participationRepository, groupLeaderboardService, userRepository, tournamentRepository);

    @Test
    void returnsTheRankAndScoreOfTheAskedUser() {
        givenGroupStartedAt(STARTED_AT);

        assertThat(service.rankOf(USER_ID, TOURNAMENT_ID))
                .isEqualTo(new GroupRankResponse(USER_ID, TOURNAMENT_ID, GROUP_ID, 2, 5));
        verifyNoInteractions(userRepository, tournamentRepository);
    }

    @Test
    void aGroupThatNeverBeganHasNoRanks() {
        givenGroupStartedAt(null);

        assertRejectedWith(ErrorCode.GROUP_NOT_STARTED);
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, USER_NOT_FOUND",
        "false, true, USER_NOT_FOUND",
        "true, false, TOURNAMENT_NOT_FOUND",
        "true, true, PARTICIPATION_NOT_FOUND"
    })
    void withoutAParticipationTheFirstMissingPartIsReported(
            boolean userExists, boolean tournamentExists, ErrorCode expected) {
        when(participationRepository.findByTournamentIdAndUserId(TOURNAMENT_ID, USER_ID))
                .thenReturn(Optional.empty());
        when(userRepository.existsById(USER_ID)).thenReturn(userExists);
        when(tournamentRepository.existsById(TOURNAMENT_ID)).thenReturn(tournamentExists);

        assertRejectedWith(expected);
        verifyNoInteractions(groupLeaderboardService);
    }

    private void givenGroupStartedAt(Instant startedAt) {
        when(participationRepository.findByTournamentIdAndUserId(TOURNAMENT_ID, USER_ID))
                .thenReturn(Optional.of(new Participation(TOURNAMENT_ID, GROUP_ID, USER_ID, Country.FRANCE)));
        when(groupLeaderboardService.leaderboardOf(GROUP_ID))
                .thenReturn(new GroupLeaderboardResponse(
                        TOURNAMENT_ID,
                        GROUP_ID,
                        startedAt,
                        List.of(
                                new GroupLeaderboardEntry(8L, "player_8", Country.TURKEY, 9),
                                new GroupLeaderboardEntry(USER_ID, "player_42", Country.FRANCE, 5),
                                new GroupLeaderboardEntry(9L, "player_9", Country.GERMANY, 1))));
    }

    private void assertRejectedWith(ErrorCode expected) {
        assertThatThrownBy(() -> service.rankOf(USER_ID, TOURNAMENT_ID))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(expected));
    }
}
