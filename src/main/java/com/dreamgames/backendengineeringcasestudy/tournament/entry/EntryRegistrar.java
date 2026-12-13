package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentInfo;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EntryRegistrar {

    private final UserRepository userRepository;
    private final ParticipationRepository participationRepository;
    private final Matchmaker matchmaker;

    public EntryRegistrar(
            UserRepository userRepository, ParticipationRepository participationRepository, Matchmaker matchmaker) {
        this.userRepository = userRepository;
        this.participationRepository = participationRepository;
        this.matchmaker = matchmaker;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = TransactionTimeouts.WRITE_SECONDS)
    public long register(long userId, TournamentInfo tournament) {
        // the user lock serializes one user's entries before any check runs
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(UserNotFoundException::new);
        if (participationRepository.existsByTournamentIdAndUserId(tournament.id(), userId)) {
            throw new EntryRejectedException(ErrorCode.ALREADY_ENTERED);
        }
        rejectIfIneligible(user);
        // charge before join: the country lock is held to commit, keep it short
        if (userRepository.chargeFee(userId, EntryEligibility.ENTRY_FEE) != 1) {
            throw new IllegalStateException("Entry fee not charged");
        }
        return matchmaker.join(tournament.id(), userId, user.getCountry());
    }

    private static void rejectIfIneligible(User user) {
        switch (EntryEligibility.check(user.getLevel(), user.getCoins())) {
            case LEVEL_TOO_LOW -> throw new EntryRejectedException(ErrorCode.LEVEL_TOO_LOW);
            case INSUFFICIENT_COINS -> throw new EntryRejectedException(ErrorCode.INSUFFICIENT_COINS);
            case ELIGIBLE -> {}
        }
    }
}
