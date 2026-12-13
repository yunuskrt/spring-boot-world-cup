package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.leaderboard.country.CountryScore;
import com.dreamgames.backendengineeringcasestudy.leaderboard.country.CountryScoreRepository;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentSchedule;
import com.dreamgames.backendengineeringcasestudy.tournament.entry.EntryEligibility;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentScorer {

    private final ParticipationRepository participationRepository;
    private final CountryScoreRepository countryScoreRepository;
    private final Clock clock;

    public TournamentScorer(
            ParticipationRepository participationRepository,
            CountryScoreRepository countryScoreRepository,
            Clock clock) {
        this.participationRepository = participationRepository;
        this.countryScoreRepository = countryScoreRepository;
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
        LocalDate today = TournamentSchedule.dateOf(now);
        // 0 rows is normal: not entered today, or the group is still waiting
        if (participationRepository.addPoint(userId, today, now) == 1) {
            addCountryPoint(userId, today);
        }
    }

    // keep this last: players of a country may wait for this row's lock
    private void addCountryPoint(long userId, LocalDate today) {
        if (countryScoreRepository.addPoint(userId, today, CountryScore.shardOf(userId)) == 0) {
            throw new IllegalStateException("Scored participation missing for the country total");
        }
    }
}
