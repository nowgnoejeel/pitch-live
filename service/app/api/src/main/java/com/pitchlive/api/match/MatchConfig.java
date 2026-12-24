package com.pitchlive.api.match;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class MatchConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
