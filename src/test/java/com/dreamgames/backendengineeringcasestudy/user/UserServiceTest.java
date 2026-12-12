package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Random;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class UserServiceTest {

    private static final long SEED = 42;
    private static final long GENERATED_ID = 7;

    private UserRepository userRepository;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        userService = new UserService(userRepository, new Random(SEED));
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

    private static DataIntegrityViolationException violationOf(String constraint) {
        return new DataIntegrityViolationException(
                "violation", new ConstraintViolationException("violation", new SQLException(), constraint));
    }
}
