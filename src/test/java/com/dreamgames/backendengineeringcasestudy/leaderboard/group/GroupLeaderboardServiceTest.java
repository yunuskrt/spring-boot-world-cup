package com.dreamgames.backendengineeringcasestudy.leaderboard.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentGroup;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentGroupRepository;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GroupLeaderboardServiceTest {

    private static final long TOURNAMENT_ID = 7L;
    private static final long GROUP_ID = 3L;

    private final TournamentGroupRepository groupRepository = mock(TournamentGroupRepository.class);
    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final GroupLeaderboardService service =
            new GroupLeaderboardService(groupRepository, participationRepository);

    @Test
    void combinesTheGroupWithItsEntries() {
        List<GroupLeaderboardEntry> entries = List.of(new GroupLeaderboardEntry(42L, "player_42", Country.FRANCE, 0));
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.of(TournamentGroup.openIn(TOURNAMENT_ID, 0)));
        when(participationRepository.findGroupEntries(GROUP_ID)).thenReturn(entries);

        assertThat(service.leaderboardOf(GROUP_ID))
                .isEqualTo(new GroupLeaderboardResponse(TOURNAMENT_ID, GROUP_ID, null, entries));
    }

    @Test
    void unknownGroupThrowsGroupNotFoundAndReadsNoEntries() {
        when(groupRepository.findById(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.leaderboardOf(GROUP_ID)).isInstanceOf(GroupNotFoundException.class);
        verifyNoInteractions(participationRepository);
    }
}
