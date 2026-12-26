package com.sahilkumar.krikbuzz.monitoring;

import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.event.JobQueue;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Queue depths, sampled so that a metrics scrape never waits on the database. */
@Component
@ConditionalOnRole("outbox")
public class BacklogMetrics {

    private final JobQueue jobs;
    private final JdbcClient jdbc;
    private final AtomicLong aiPending;
    private final AtomicLong outboxPending;

    public BacklogMetrics(JobQueue jobs, JdbcClient jdbc, MeterRegistry metrics) {
        this.jobs = jobs;
        this.jdbc = jdbc;
        this.aiPending = metrics.gauge("ai_pending_jobs", new AtomicLong());
        this.outboxPending = metrics.gauge("outbox_pending_events", new AtomicLong());
    }

    @Scheduled(fixedDelay = 10_000)
    void sample() {
        aiPending.set(jobs.countPending());
        outboxPending.set(jdbc.sql("select count(*) from outbox_events where status = 'PENDING'").query(Long.class).single());
    }
}
