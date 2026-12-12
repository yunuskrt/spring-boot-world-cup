package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Matchmaker {

    private static final String NEW_GROUP_LOCK = "NEW_GROUP";

    private final TournamentGroupRepository groupRepository;
    private final ParticipationRepository participationRepository;
    private final Clock clock;

    public Matchmaker(
            TournamentGroupRepository groupRepository, ParticipationRepository participationRepository, Clock clock) {
        this.groupRepository = groupRepository;
        this.participationRepository = participationRepository;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long join(long tournamentId, long userId, Country country) {
        groupRepository.lock(country.name());
        long groupId = groupRepository
                .findOpenGroupWithout(tournamentId, country.name())
                .orElseGet(() -> openGroup(tournamentId, country));
        // lock the group before the insert's FK check takes a shared lock on it
        groupRepository.addMember(groupId);
        participationRepository.save(new Participation(tournamentId, groupId, userId, country));
        groupRepository.markStarted(groupId, clock.instant(), TournamentGroup.SIZE);
        return groupId;
    }

    private long openGroup(long tournamentId, Country country) {
        // another country may have just opened one; look again under the lock
        groupRepository.lock(NEW_GROUP_LOCK);
        return groupRepository
                .findOpenGroupWithout(tournamentId, country.name())
                .orElseGet(() -> groupRepository
                        .save(TournamentGroup.openIn(tournamentId))
                        .getId());
    }
}
