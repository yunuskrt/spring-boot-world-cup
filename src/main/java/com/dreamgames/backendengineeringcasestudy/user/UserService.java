package com.dreamgames.backendengineeringcasestudy.user;

import com.dreamgames.backendengineeringcasestudy.common.TransactionTimeouts;
import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentScorer;
import java.time.Clock;
import java.util.random.RandomGenerator;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    // MySQL may report the key with its table prefix: users.uk_users_username
    private static final String USERNAME_KEY = "uk_users_username";

    private final UserRepository userRepository;
    private final RandomGenerator randomGenerator;
    private final TournamentScorer tournamentScorer;
    private final FeeRefunder feeRefunder;
    private final Clock clock;

    public UserService(
            UserRepository userRepository,
            RandomGenerator randomGenerator,
            TournamentScorer tournamentScorer,
            FeeRefunder feeRefunder,
            Clock clock) {
        this.userRepository = userRepository;
        this.randomGenerator = randomGenerator;
        this.tournamentScorer = tournamentScorer;
        this.feeRefunder = feeRefunder;
        this.clock = clock;
    }

    @Transactional
    public UserProgressResponse createUser(CreateUserRequest request) {
        User user = User.newPlayer(request.username(), Country.random(randomGenerator));
        try {
            return UserProgressResponse.from(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            if (violatesUsernameKey(ex)) {
                throw new UsernameTakenException();
            }
            throw ex;
        }
    }

    // read committed: no gap lock on participations for users not entered
    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = TransactionTimeouts.WRITE_SECONDS)
    public UserProgressResponse levelUp(long userId) {
        if (userRepository.levelUp(userId, User.LEVEL_UP_COINS) == 0) {
            throw new UserNotFoundException();
        }
        feeRefunder.refundPending(userId, clock.instant());
        User user = userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
        tournamentScorer.recordLevelUp(userId, user.getLevel());
        return UserProgressResponse.from(user);
    }

    private static boolean violatesUsernameKey(DataIntegrityViolationException ex) {
        for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                String constraint = violation.getConstraintName();
                return constraint != null && constraint.endsWith(USERNAME_KEY);
            }
        }
        return false;
    }
}
