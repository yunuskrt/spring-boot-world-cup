package com.dreamgames.backendengineeringcasestudy.tournament;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class TournamentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(TournamentService.class);

    private final TournamentRepository tournamentRepository;
    private final Clock clock;

    public TournamentService(TournamentRepository tournamentRepository, Clock clock) {
        this.tournamentRepository = tournamentRepository;
        this.clock = clock;
    }

    public Optional<TournamentInfo> currentTournament() {
        // each step needs its own MySQL snapshot to see a racing insert
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException("currentTournament() must run outside a transaction");
        }
        Instant now = clock.instant();
        if (!TournamentSchedule.isOpen(now)) {
            return Optional.empty();
        }
        LocalDate date = TournamentSchedule.dateOf(now);
        Tournament tournament = tournamentRepository.findByDate(date).orElseGet(() -> create(date));
        return Optional.of(TournamentInfo.from(tournament));
    }

    private Tournament create(LocalDate date) {
        try {
            tournamentRepository.insertIfAbsent(date, TournamentSchedule.startOf(date), TournamentSchedule.endOf(date));
        } catch (PessimisticLockingFailureException deadlockLoser) {
            // MySQL may deadlock racing upserts; the winner has inserted the row
            LOGGER.debug("Tournament insert for {} lost a lock race; reading the winner's row", date);
        }
        return tournamentRepository
                .findByDate(date)
                .orElseThrow(() -> new IllegalStateException("Tournament row missing after insert"));
    }
}
