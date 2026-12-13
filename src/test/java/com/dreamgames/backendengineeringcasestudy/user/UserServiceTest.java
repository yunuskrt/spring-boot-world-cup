package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dreamgames.backendengineeringcasestudy.tournament.group.FeeRefunder;
import com.dreamgames.backendengineeringcasestudy.tournament.group.TournamentScorer;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Random;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class UserServiceTest {

    private static final long SEED = 42;
    private static final long GENERATED_ID = 7;
    private static final Instant NOW = Instant.parse("2026-12-12T10:15:30Z");

    private UserRepository userRepository;
    private TournamentScorer tournamentScorer;
    private FeeRefunder feeRefunder;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        tournamentScorer = mock(TournamentScorer.class);
        feeRefunder = mock(FeeRefunder.class);
        userService = new UserService(
                userRepository, new Random(SEED), tournamentScorer, feeRefunder, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsUserWithStartingValuesAndRandomCountry() {
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", GENERATED_ID);
            return user;
        });

        UserProgressResponse response = userService.createUser(new CreateUserRequest("player_1"));

        assertThat(response)
                .isEqualTo(
                        new UserProgressResponse(GENERATED_ID, "player_1", 1, 5_000, Country.random(new Random(SEED))));
    }

    @Test
    void turnsUsernameKeyViolationIntoUsernameTaken() {
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(violationOf("users.uk_users_username"));

        assertThatThrownBy(() -> userService.createUser(new CreateUserRequest("taken")))
                .isInstanceOf(UsernameTakenException.class);
    }

    @Test
    void rethrowsOtherIntegrityViolations() {
        DataIntegrityViolationException other = violationOf("chk_users_coins");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(other);

        assertThatThrownBy(() -> userService.createUser(new CreateUserRequest("player_1")))
                .isSameAs(other);
    }

    @Test
    void rethrowsViolationWithoutConstraintName() {
        DataIntegrityViolationException unnamed = new DataIntegrityViolationException("unknown");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(unnamed);

        assertThatThrownBy(() -> userService.createUser(new CreateUserRequest("player_1")))
                .isSameAs(unnamed);
    }

    @Test
    void levelUpAddsOneLevelAndTwentyFiveCoinsAndReturnsTheRowReadBack() {
        User levelled = new User("player_1", 2, 5_025, Country.FRANCE);
        ReflectionTestUtils.setField(levelled, "id", GENERATED_ID);
        when(userRepository.levelUp(GENERATED_ID, 25)).thenReturn(1);
        when(userRepository.findById(GENERATED_ID)).thenReturn(Optional.of(levelled));

        UserProgressResponse response = userService.levelUp(GENERATED_ID);

        assertThat(response).isEqualTo(new UserProgressResponse(GENERATED_ID, "player_1", 2, 5_025, Country.FRANCE));
        verify(userRepository).levelUp(GENERATED_ID, User.LEVEL_UP_COINS);
    }

    @Test
    void levelUpRefundsThenReadsBackThenScoresWithTheNewLevel() {
        User levelled = new User("player_1", 21, 5_025, Country.FRANCE);
        ReflectionTestUtils.setField(levelled, "id", GENERATED_ID);
        when(userRepository.levelUp(GENERATED_ID, User.LEVEL_UP_COINS)).thenReturn(1);
        when(userRepository.findById(GENERATED_ID)).thenReturn(Optional.of(levelled));

        userService.levelUp(GENERATED_ID);

        InOrder order = inOrder(userRepository, feeRefunder, tournamentScorer);
        order.verify(userRepository).levelUp(GENERATED_ID, User.LEVEL_UP_COINS);
        order.verify(feeRefunder).refundPending(GENERATED_ID, NOW);
        order.verify(userRepository).findById(GENERATED_ID);
        order.verify(tournamentScorer).recordLevelUp(GENERATED_ID, 21);
    }

    @Test
    void levelUpOfUnknownUserThrowsUserNotFoundAndReadsNothing() {
        when(userRepository.levelUp(GENERATED_ID, User.LEVEL_UP_COINS)).thenReturn(0);

        assertThatThrownBy(() -> userService.levelUp(GENERATED_ID)).isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).findById(anyLong());
        verifyNoInteractions(feeRefunder, tournamentScorer);
    }

    private static DataIntegrityViolationException violationOf(String constraint) {
        return new DataIntegrityViolationException(
                "violation", new ConstraintViolationException("violation", new SQLException(), constraint));
    }
}
