package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.tournament.TournamentSchedule;
import com.dreamgames.backendengineeringcasestudy.tournament.entry.EntryEligibility;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentScorer {

    private final ParticipationRepository participationRepository;
    private final Clock clock;

    public TournamentScorer(ParticipationRepository participationRepository, Clock clock) {
        this.participationRepository = participationRepository;
        this.clock = clock;
    }

    // joins the level-up's transaction, so the point commits with the level
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordLevelUp(long userId, int newLevel) {
        // entry needs level 20, so a member is at 21 or more after a level-up
        if (newLevel <= EntryEligibility.MINIMUM_LEVEL) {
            return;
        }
        Instant now = clock.instant();
        if (!TournamentSchedule.isOpen(now)) {
            return;
        }
        // 0 rows is normal: not entered today, or the group is still waiting
        participationRepository.addPoint(userId, TournamentSchedule.dateOf(now), now);
    }
}
