package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.common.BusinessException;
import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardResponse;
import com.dreamgames.backendengineeringcasestudy.leaderboard.group.GroupLeaderboardService;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentInfo;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentService;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TournamentEntryServiceTest {

    private static final long USER_ID = 42L;
    private static final TournamentInfo TOURNAMENT = new TournamentInfo(
            7L,
            LocalDate.of(2026, 12, 12),
            Instant.parse("2026-12-12T00:00:00Z"),
            Instant.parse("2026-12-12T20:00:00Z"));

    private final UserRepository userRepository = mock(UserRepository.class);
    private final TournamentService tournamentService = mock(TournamentService.class);
    private final EntryRegistrar entryRegistrar = mock(EntryRegistrar.class);
    private final GroupLeaderboardService groupLeaderboardService = mock(GroupLeaderboardService.class);
    private final TournamentEntryService service =
            new TournamentEntryService(userRepository, tournamentService, entryRegistrar, groupLeaderboardService);

    @Test
    void rejectsAnUnknownUserBeforeLookingUpTheTournament() {
        when(userRepository.existsById(USER_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.enter(USER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
        verifyNoInteractions(tournamentService, entryRegistrar, groupLeaderboardService);
    }

    @Test
    void rejectsEntryWhenNoTournamentIsRunning() {
        when(userRepository.existsById(USER_ID)).thenReturn(true);
        when(tournamentService.currentTournament()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.enter(USER_ID))
                .isInstanceOf(EntryRejectedException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.TOURNAMENT_NOT_ACTIVE);
        verifyNoInteractions(entryRegistrar, groupLeaderboardService);
    }

    @Test
    void registersTheUserThenReturnsTheirGroupsLeaderboard() {
        GroupLeaderboardResponse expected = new GroupLeaderboardResponse(7L, 3L, null, List.of());
        when(userRepository.existsById(USER_ID)).thenReturn(true);
        when(tournamentService.currentTournament()).thenReturn(Optional.of(TOURNAMENT));
        when(entryRegistrar.register(USER_ID, TOURNAMENT)).thenReturn(3L);
        when(groupLeaderboardService.leaderboardOf(3L)).thenReturn(expected);

        assertThat(service.enter(USER_ID)).isSameAs(expected);
    }
}
