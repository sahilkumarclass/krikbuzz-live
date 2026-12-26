package com.sahilkumar.krikbuzz.ai;

import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@ConditionalOnRole("ai-worker")
public class AiWorkerConfig {

    /** One thread each for commentary, summaries and push: slow model calls never occupy shared scheduler threads. */
    @Bean
    ThreadPoolTaskScheduler aiScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("ai-worker-");
        return scheduler;
    }
}
