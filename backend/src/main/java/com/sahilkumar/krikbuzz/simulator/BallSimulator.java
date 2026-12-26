package com.sahilkumar.krikbuzz.simulator;

import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Receipt;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Trigger;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Wakes when the persisted next_delivery_at is due and asks for a ball. Running a second simulator is safe: whichever
 * gets the match lock first bowls, the other sees the new due time and goes back to sleep.
 */
@Slf4j
@Profile("simulator-test")
@Component
@ConditionalOnRole("simulator")
public class BallSimulator {

    private static final long MAX_RETRY_MS = 2000;

    private final BallDeliveryService deliveries;
    private final AppProperties.Simulator config;
    private final Clock clock;
    private final Counter generated;
    private final Timer interval;
    private final ScheduledExecutorService executor =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "simulator"));
    private int failures;
    private Instant lastBall;

    public BallSimulator(BallDeliveryService deliveries, AppProperties props, Clock clock, MeterRegistry metrics) {
        this.deliveries = deliveries;
        this.config = props.simulator();
        this.clock = clock;
        this.generated = Counter.builder("balls_generated").register(metrics);
        this.interval = Timer.builder("ball_generation_interval").publishPercentileHistogram().register(metrics);
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        if (config.enabled()) {
            log.info("Simulator started matchId={} intervalMs={}", config.matchId(), config.intervalMs());
            executor.execute(this::tick);
        }
    }

    private void tick() {
        long delay;
        try {
            Receipt receipt = deliveries.deliver(config.matchId(), Trigger.SCHEDULED);
            failures = 0;
            if (receipt.ball() != null) {
                recordBall(receipt.ball().timestamp());
            }
            delay = Math.max(0, Duration.between(clock.instant(), receipt.nextDeliveryAt()).toMillis() + 1);
        } catch (RuntimeException e) {
            // Nothing was committed, so the same ball is simply attempted again.
            delay = Math.min(MAX_RETRY_MS, 200L << Math.min(failures++, 4));
            log.warn("Delivery failed matchId={}, retrying in {} ms: {}", config.matchId(), delay, e.toString());
        }
        if (!executor.isShutdown()) {
            executor.schedule(this::tick, delay, TimeUnit.MILLISECONDS);
        }
    }

    private void recordBall(Instant at) {
        generated.increment();
        if (lastBall != null) {
            interval.record(Duration.between(lastBall, at));
        }
        lastBall = at;
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
    }
}
