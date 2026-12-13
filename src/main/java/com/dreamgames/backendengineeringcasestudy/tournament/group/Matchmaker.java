package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.user.Country;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Matchmaker {

    private static final String NEW_GROUP_LOCK = "NEW_GROUP";
    private static final int FIRST_LANE = 0;

    private final TournamentGroupRepository groupRepository;
    private final ParticipationRepository participationRepository;
    private final Clock clock;

    public Matchmaker(
            TournamentGroupRepository groupRepository, ParticipationRepository participationRepository, Clock clock) {
        this.groupRepository = groupRepository;
        this.participationRepository = participationRepository;
        this.clock = clock;
    }

    // a lane's groups are only joined under its country lock, so same-country
    // entries in different lanes never meet in one group
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long join(long tournamentId, long userId, Country country) {
        int lane = lockLane(tournamentId, country);
        long groupId = groupRepository
                .findOpenGroupWithout(tournamentId, lane, country.name())
                .orElseGet(() -> openGroup(tournamentId, lane, country));
        // lock the group before the insert's FK check takes a shared lock on it
        groupRepository.addMember(groupId);
        participationRepository.save(new Participation(tournamentId, groupId, userId, country));
        groupRepository.markStarted(groupId, clock.instant(), TournamentGroup.SIZE);
        return groupId;
    }

    // the oldest group's lane when free, else any free lane, else wait for it
    private int lockLane(long tournamentId, Country country) {
        int preferred = groupRepository
                .findOpenLaneWithout(tournamentId, country.name())
                .orElse(FIRST_LANE);
        return groupRepository
                .tryLockLane(country.name(), preferred)
                .or(() -> groupRepository.tryLockAnyLane(country.name()))
                .orElseGet(() -> groupRepository.lockLane(country.name(), preferred));
    }

    private long openGroup(long tournamentId, int lane, Country country) {
        // another country may have just opened one; look again under the lock
        groupRepository.lockLane(NEW_GROUP_LOCK, lane);
        return groupRepository
                .findOpenGroupWithout(tournamentId, lane, country.name())
                .orElseGet(() -> groupRepository
                        .save(TournamentGroup.openIn(tournamentId, lane))
                        .getId());
    }
}
