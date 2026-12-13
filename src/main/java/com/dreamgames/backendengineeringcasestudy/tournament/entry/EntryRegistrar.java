package com.dreamgames.backendengineeringcasestudy.tournament.entry;

import com.dreamgames.backendengineeringcasestudy.common.ErrorCode;
import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.tournament.TournamentInfo;
import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.Matchmaker;
import com.dreamgames.backendengineeringcasestudy.tournament.group.ParticipationRepository;
import com.dreamgames.backendengineeringcasestudy.user.User;
import com.dreamgames.backendengineeringcasestudy.user.UserNotFoundException;
import com.dreamgames.backendengineeringcasestudy.user.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EntryRegistrar {

    private final UserRepository userRepository;
    private final ParticipationRepository participationRepository;
    private final Matchmaker matchmaker;
    private final FeeRefunder feeRefunder;
    private final Clock clock;

    public EntryRegistrar(
            UserRepository userRepository,
            ParticipationRepository participationRepository,
            Matchmaker matchmaker,
            FeeRefunder feeRefunder,
            Clock clock) {
        this.userRepository = userRepository;
        this.participationRepository = participationRepository;
        this.matchmaker = matchmaker;
        this.feeRefunder = feeRefunder;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = TransactionTimeouts.WRITE_SECONDS)
    public long register(long userId, TournamentInfo tournament) {
        // the user lock serializes one user's entries before any check runs
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(UserNotFoundException::new);
        long refunded = feeRefunder.refundPending(userId, clock.instant());
        if (participationRepository.existsByTournamentIdAndUserId(tournament.id(), userId)) {
            throw new EntryRejectedException(ErrorCode.ALREADY_ENTERED);
        }
        if (hasUnclaimedResult(userId)) {
            throw new EntryRejectedException(ErrorCode.UNCLAIMED_REWARD);
        }
        // the refund changed coins in SQL; the locked entity still has the old value
        rejectIfIneligible(user.getLevel(), user.getCoins() + refunded);
        // charge before join: the country lock is held to commit, keep it short
        if (userRepository.chargeFee(userId, EntryEligibility.ENTRY_FEE) != 1) {
            throw new IllegalStateException("Entry fee not charged");
        }
        return matchmaker.join(tournament.id(), userId, user.getCountry());
    }

    // every place in a started group claims; an unfilled one was refunded
    private boolean hasUnclaimedResult(long userId) {
        return participationRepository
                .findLastEntry(userId)
                .filter(entry -> entry.startedAt() != null && entry.rewardClaimedAt() == null)
                .isPresent();
    }

    private static void rejectIfIneligible(int level, long coins) {
        switch (EntryEligibility.check(level, coins)) {
            case LEVEL_TOO_LOW -> throw new EntryRejectedException(ErrorCode.LEVEL_TOO_LOW);
            case INSUFFICIENT_COINS -> throw new EntryRejectedException(ErrorCode.INSUFFICIENT_COINS);
            case ELIGIBLE -> {}
        }
    }
}
