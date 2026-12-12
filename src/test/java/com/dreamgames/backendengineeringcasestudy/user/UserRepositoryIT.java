package com.dreamgames.backendengineeringcasestudy.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@SpringBootTest
@Import({TestcontainersConfiguration.class, DatabaseCleaner.class})
class UserRepositoryIT {

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void clearUsers() {
        databaseCleaner.clean();
    }

    @Test
    void savesAndReadsBackUser() {
        User saved = userRepository.saveAndFlush(new User("player_1", 1, 5000, Country.FRANCE));

        User loaded = userRepository.findById(saved.getId()).orElseThrow();

        assertThat(loaded.getId()).isPositive();
        assertThat(loaded.getUsername()).isEqualTo("player_1");
        assertThat(loaded.getLevel()).isEqualTo(1);
        assertThat(loaded.getCoins()).isEqualTo(5000);
        assertThat(loaded.getCountry()).isEqualTo(Country.FRANCE);
    }

    @Test
    void rejectsDuplicateUsername() {
        userRepository.saveAndFlush(new User("taken", 1, 5000, Country.TURKEY));

        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("taken", 1, 5000, Country.GERMANY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsNegativeCoins() {
        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("broke", 1, -1, Country.TURKEY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void acceptsZeroCoins() {
        assertThat(userRepository
                        .saveAndFlush(new User("zero", 1, 0, Country.TURKEY))
                        .getId())
                .isPositive();
    }

    @Test
    void rejectsLevelBelowOne() {
        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("newbie", 0, 5000, Country.TURKEY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
