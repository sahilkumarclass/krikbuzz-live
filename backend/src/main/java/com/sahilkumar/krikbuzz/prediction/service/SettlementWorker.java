package com.sahilkumar.krikbuzz.prediction.service;

import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.leaderboard.LeaderboardService;
import com.sahilkumar.krikbuzz.prediction.service.OverResultRecorder.OverClosed;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Runs off the simulator thread so that settling many predictions cannot delay the next ball. */
@Slf4j
@Profile("simulator-test")
@Component
@ConditionalOnRole("simulator")
@RequiredArgsConstructor
public class SettlementWorker {

    private final SettlementService settlements;
    private final LeaderboardService leaderboard;
    private final TaskScheduler scheduler;

    @TransactionalEventListener
    void onOverClosed(OverClosed event) {
        scheduler.schedule(this::run, scheduler.getClock().instant());
    }

    /** Picks up overs closed by an admin on an API instance, and any left by a crash. */
    @Scheduled(fixedDelay = 1000)
    void run() {
        Set<String> touched = new LinkedHashSet<>();
        try {
            Optional<String> settled;
            while ((settled = settlements.settleNext()).isPresent()) {
                touched.add(settled.get());
            }
        } catch (RuntimeException e) {
            log.warn("Settlement failed, will retry: {}", e.getMessage());
        }
        touched.forEach(leaderboard::refreshCache);
    }
}
