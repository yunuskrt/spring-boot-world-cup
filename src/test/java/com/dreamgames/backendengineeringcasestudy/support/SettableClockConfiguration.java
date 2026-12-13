package com.dreamgames.backendengineeringcasestudy.support;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class SettableClockConfiguration {

    @Bean
    @Primary
    SettableClock settableClock() {
        return new SettableClock(FixedClockConfiguration.NOW);
    }
}
