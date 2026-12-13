package com.dreamgames.backendengineeringcasestudy.tournament.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
    private static final int LANE = 2;
    private static final int OTHER_LANE = 5;
    private static final String COUNTRY = Country.FRANCE.name();

    private final TournamentGroupRepository groupRepository = mock(TournamentGroupRepository.class);
    private final ParticipationRepository participationRepository = mock(ParticipationRepository.class);
    private final Matchmaker matchmaker =
            new Matchmaker(groupRepository, participationRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void joinsTheOldestGroupInItsLaneLockingLaneThenGroupBeforeTheInsert() {
        preferLane(LANE);
        when(groupRepository.tryLockLane(COUNTRY, LANE)).thenReturn(Optional.of(LANE));
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(OPEN_GROUP_ID);
        InOrder order = inOrder(groupRepository, participationRepository);
        order.verify(groupRepository).findOpenLaneWithout(TOURNAMENT_ID, COUNTRY);
        order.verify(groupRepository).tryLockLane(COUNTRY, LANE);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY);
        order.verify(groupRepository).addMember(OPEN_GROUP_ID);
        order.verify(participationRepository).save(any(Participation.class));
        order.verify(groupRepository).markStarted(OPEN_GROUP_ID, NOW, TournamentGroup.SIZE);
        verify(groupRepository, never()).tryLockAnyLane(any());
        verify(groupRepository, never()).lockLane(any(), anyInt());
        verify(groupRepository, never()).save(any());
    }

    @Test
    void startsInTheFirstLaneWhenNoGroupIsOpen() {
        when(groupRepository.tryLockLane(COUNTRY, 0)).thenReturn(Optional.of(0));
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, 0, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));

        matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        verify(groupRepository).tryLockLane(COUNTRY, 0);
        verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, 0, COUNTRY);
    }

    @Test
    void movesToAnotherFreeLaneWhenThePreferredOneIsBusy() {
        preferLane(LANE);
        when(groupRepository.tryLockAnyLane(COUNTRY)).thenReturn(Optional.of(OTHER_LANE));
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, OTHER_LANE, COUNTRY))
                .thenReturn(Optional.of(OPEN_GROUP_ID));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(OPEN_GROUP_ID);
        verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, OTHER_LANE, COUNTRY);
        verify(groupRepository, never()).lockLane(any(), anyInt());
    }

    @Test
    void waitsForThePreferredLaneWhenEveryLaneIsBusy() {
        preferLane(LANE);
        when(groupRepository.lockLane(COUNTRY, LANE)).thenReturn(LANE);
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));

        matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        InOrder order = inOrder(groupRepository);
        order.verify(groupRepository).tryLockLane(COUNTRY, LANE);
        order.verify(groupRepository).tryLockAnyLane(COUNTRY);
        order.verify(groupRepository).lockLane(COUNTRY, LANE);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY);
    }

    @Test
    void opensAGroupOnlyAfterTakingTheLanesNewGroupLockAndLookingAgain() {
        lockedLane(LANE);
        when(groupRepository.save(any(TournamentGroup.class))).thenAnswer(call -> withId(call.getArgument(0)));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(NEW_GROUP_ID);
        InOrder order = inOrder(groupRepository, participationRepository);
        order.verify(groupRepository).tryLockLane(COUNTRY, LANE);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY);
        order.verify(groupRepository).lockLane("NEW_GROUP", LANE);
        order.verify(groupRepository).findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY);
        order.verify(groupRepository).save(any(TournamentGroup.class));
        order.verify(groupRepository).addMember(NEW_GROUP_ID);
        order.verify(participationRepository).save(any(Participation.class));
        order.verify(groupRepository).markStarted(NEW_GROUP_ID, NOW, TournamentGroup.SIZE);
    }

    @Test
    void opensTheNewGroupEmptyInTheGivenTournamentAndLane() {
        lockedLane(LANE);
        when(groupRepository.save(any(TournamentGroup.class))).thenAnswer(call -> withId(call.getArgument(0)));
        ArgumentCaptor<TournamentGroup> opened = ArgumentCaptor.forClass(TournamentGroup.class);

        matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        verify(groupRepository).save(opened.capture());
        assertThat(opened.getValue().getTournamentId()).isEqualTo(TOURNAMENT_ID);
        assertThat(opened.getValue().getLane()).isEqualTo(LANE);
        assertThat(opened.getValue().getMemberCount()).isZero();
        assertThat(opened.getValue().getStartedAt()).isNull();
    }

    @Test
    void joinsTheGroupAnotherCountryOpenedInsteadOfOpeningASecond() {
        lockedLane(LANE);
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(OPEN_GROUP_ID));

        long groupId = matchmaker.join(TOURNAMENT_ID, USER_ID, Country.FRANCE);

        assertThat(groupId).isEqualTo(OPEN_GROUP_ID);
        verify(groupRepository, never()).save(any());
        verify(groupRepository).addMember(OPEN_GROUP_ID);
    }

    @Test
    void savesTheParticipationWithTheUsersCountryAndNoScore() {
        lockedLane(LANE);
        when(groupRepository.findOpenGroupWithout(TOURNAMENT_ID, LANE, COUNTRY)).thenReturn(Optional.of(OPEN_GROUP_ID));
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

    private void preferLane(int lane) {
        when(groupRepository.findOpenLaneWithout(TOURNAMENT_ID, COUNTRY)).thenReturn(Optional.of(lane));
    }

    private void lockedLane(int lane) {
        preferLane(lane);
        when(groupRepository.tryLockLane(COUNTRY, lane)).thenReturn(Optional.of(lane));
    }

    private static TournamentGroup withId(TournamentGroup group) {
        ReflectionTestUtils.setField(group, "id", NEW_GROUP_ID);
        return group;
    }
}
