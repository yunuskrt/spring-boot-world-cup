package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class MatchmakerTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:15:30Z");
    private static final long TOURNAMENT_ID = 7L;
    private static final long USER_ID = 42L;
    private static final long OPEN_GROUP_ID = 3L;
    private static final long NEW_GROUP_ID = 11L;
    private static final String COUNTRY = Country.FRANCE.name();

    private final TournamentGroupRepository groupRepository = mock(TournamentGroupRepository.class);
    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final Matchmaker matchmaker =
            new Matchmaker(groupRepository, participationRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void joinsTheOpenGroupLockingCountryThenGroupBeforeTheInsert() {
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(OPEN_GROUP_ID);
        InOrder order = inOrder(groupRepository, participationRepository);
        order.verify(groupRepository).lock(COUNTRY);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, COUNTRY);
        order.verify(groupRepository).addMember(OPEN_GROUP_ID);
        order.verify(participationRepository).save(any(Participation.class));
        order.verify(groupRepository).markStarted(OPEN_GROUP_ID, NOW, TournamentGroup.SIZE);
        verify(groupRepository, never()).lock("NEW_GROUP");
        verify(groupRepository, never()).save(any());
    }

    @Test
    void opensAGroupOnlyAfterTakingTheNewGroupLockAndLookingAgain() {
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, COUNTRY)).thenReturn(Optional.empty());
        when(groupRepository.save(any(TournamentGroup.class))).thenAnswer(call -> withId(call.getArgument(0)));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(NEW_GROUP_ID);
        InOrder order = inOrder(groupRepository, participationRepository);
        order.verify(groupRepository).lock(COUNTRY);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, COUNTRY);
        order.verify(groupRepository).lock("NEW_GROUP");
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, COUNTRY);
        order.verify(groupRepository).save(any(TournamentGroup.class));
        order.verify(groupRepository).addMember(NEW_GROUP_ID);
        order.verify(participationRepository).save(any(Participation.class));
        order.verify(groupRepository).markStarted(NEW_GROUP_ID, NOW, TournamentGroup.SIZE);
    }

    @Test
    void opensTheNewGroupEmptyInTheGivenTournament() {
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, COUNTRY)).thenReturn(Optional.empty());
        when(groupRepository.save(any(TournamentGroup.class))).thenAnswer(call -> withId(call.getArgument(0)));
        ArgumentCaptor<TournamentGroup> opened = ArgumentCaptor.forClass(TournamentGroup.class);

        matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        verify(groupRepository).save(opened.capture());
        assertThat(opened.getValue().getTournamentId()).isEqualTo(TOURNAMENT_ID);
        assertThat(opened.getValue().getMemberCount()).isZero();
        assertThat(opened.getValue().getStartedAt()).isNull();
    }

    @Test
    void joinsTheGroupAnotherCountryOpenedInsteadOfOpeningASecond() {
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, COUNTRY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(OPEN_GROUP_ID));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(OPEN_GROUP_ID);
        verify(groupRepository, never()).save(any());
        verify(groupRepository).addMember(OPEN_GROUP_ID);
    }

    @Test
    void savesTheParticipationWithTheUsersCountryAndNoScore() {
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));
        ArgumentCaptor<Participation> saved = ArgumentCaptor.forClass(Participation.class);

        matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        verify(participationRepository).save(saved.capture());
        Participation participation = saved.getValue();
        assertThat(participation.getTournamentId()).isEqualTo(TOURNAMENT_ID);
        assertThat(participation.getGroupId()).isEqualTo(OPEN_GROUP_ID);
        assertThat(participation.getUserId()).isEqualTo(USER_ID);
        assertThat(participation.getCountry()).isEqualTo(Country.FRANCE);
        assertThat(participation.getScore()).isZero();
    }

    private static TournamentGroup withId(TournamentGroup group) {
        ReflectionTestUtils.setField(group, "id", NEW_GROUP_ID);
        return group;
    }
}
