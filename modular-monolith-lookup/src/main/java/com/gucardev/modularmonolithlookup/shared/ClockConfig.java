package com.gucardev.modularmonolithlookup.shared;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Code asks this bean for "now" instead of calling {@code Instant.now()}, so a test can replace it with a
 * clock it moves by hand (see MutableClock in the tests). It ticks in microseconds - what the database
 * stores - so a timestamp returned on create is the same one read back later.
 */
@Configuration
class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
