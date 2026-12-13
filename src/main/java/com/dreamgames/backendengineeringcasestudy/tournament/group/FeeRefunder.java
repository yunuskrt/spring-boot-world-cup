package com.dreamgames.backendengineeringcasestudy.tournament.group;

import com.dreamgames.backendengineeringcasestudy.config.TournamentProperties;
import com.dreamgames.backendengineeringcasestudy.tournament.entry.EntryEligibility;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FeeRefunder {

    private final ParticipationRepository participationRepository;
    private final TournamentProperties tournamentProperties;
    private final Clock clock;

    public FeeRefunder(
            ParticipationRepository participationRepository, TournamentProperties tournamentProperties, Clock clock) {
        this.participationRepository = participationRepository;
        this.tournamentProperties = tournamentProperties;
        this.clock = clock;
    }

    // the caller holds the user row lock; only the newest entry can be pending
    @Transactional(propagation = Propagation.MANDATORY)
    public long refundPending(long userId) {
        Optional<Long> latest = participationRepository.findLatestParticipationId(userId);
        if (latest.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        Instant finalBefore = now.minus(tournamentProperties.resultsGrace());
        // MySQL counts both rows a refund changes, the entry and the user
        boolean refunded =
                participationRepository.refund(latest.get(), EntryEligibility.ENTRY_FEE, now, finalBefore) > 0;
        return refunded ? EntryEligibility.ENTRY_FEE : 0;
    }
}
