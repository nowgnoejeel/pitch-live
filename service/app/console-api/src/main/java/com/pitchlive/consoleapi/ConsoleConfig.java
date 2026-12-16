package com.pitchlive.consoleapi;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
class ConsoleConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** 재생 묶음 송출용. 동시에 재생하는 경기 수만큼이면 충분하다. */
    @Bean
    ThreadPoolTaskScheduler replayScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("replay-");
        return scheduler;
    }
}
