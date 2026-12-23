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

    /** 재생 묶음 송출용. 프리미어리그 한 라운드(10경기)를 동시에 재생한다. */
    @Bean
    ThreadPoolTaskScheduler replayScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(10);
        scheduler.setThreadNamePrefix("replay-");
        return scheduler;
    }
}
