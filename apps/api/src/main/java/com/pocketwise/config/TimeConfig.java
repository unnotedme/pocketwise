package com.pocketwise.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /** Single source of "now" so time-dependent logic is testable. Always UTC. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
