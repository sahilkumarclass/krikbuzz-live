package com.sahilkumar.krikbuzz.event;

import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.event.OutboxService.OutboxWritten;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays committed outbox rows to Redis. Every process with the {@code outbox} role may run it: a transaction-scoped
 * advisory lock lets one publisher drain at a time, which keeps rows in id order. A crash between the Redis publish and
 * the commit re-sends rows, so consumers deduplicate.
 */
@Slf4j
@Component
@ConditionalOnRole("outbox")
public class OutboxPublisher {

    private static final long LOCK_KEY = 0x6B72696BL; // "krik"
    private static final int BATCH = 200;

    private record Row(long id, String matchId, String eventType, String payload) {
    }

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final TransactionTemplate tx;
    private final Counter redisFailures;
    /** One thread and one queued drain are enough: a drain empties the table, so extra triggers are redundant. */
    private final ExecutorService trigger = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), r -> new Thread(r, "outbox"), new ThreadPoolExecutor.DiscardPolicy());

    public OutboxPublisher(JdbcClient jdbc, StringRedisTemplate redis, TransactionTemplate tx, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.tx = tx;
        this.redisFailures = Counter.builder("redis_connection_failures").register(metrics);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void afterCommit(OutboxWritten event) {
        trigger.execute(this::drainQuietly);
    }

    /** Covers rows written by processes without this role, crashes, and retries after a Redis outage. */
    @Scheduled(fixedDelay = 100)
    void poll() {
        trigger.execute(this::drainQuietly);
    }

    private void drainQuietly() {
        try {
            while (Boolean.TRUE.equals(tx.execute(s -> publishBatch()))) {
                // keep going while full batches come back
            }
        } catch (RuntimeException e) {
            log.warn("Outbox drain failed, will retry: {}", e.getMessage());
        }
    }

    /** @return whether more rows may be waiting */
    boolean publishBatch() {
        if (!jdbc.sql("select pg_try_advisory_xact_lock(?)").param(LOCK_KEY).query(Boolean.class).single()) {
            return false;
        }
        List<Row> rows = jdbc.sql("""
                select id, aggregate_id as match_id, event_type, payload from outbox_events
                where status = 'PENDING' and next_attempt_at <= now() order by id limit ?""")
                .param(BATCH).query(Row.class).list();
        if (rows.isEmpty()) {
            return false;
        }
        long publishedUpTo = -1;
        try {
            for (Row row : rows) {
                redis.convertAndSend("match:" + row.matchId() + ":" + EventType.valueOf(row.eventType()).channel,
                        row.payload());
                publishedUpTo = row.id();
            }
        } catch (DataAccessException e) {
            redisFailures.increment();
            log.warn("Redis publish failed ({}); {} events stay queued", e.getMessage(), rows.size());
        }
        long upTo = publishedUpTo;
        List<Long> done = rows.stream().map(Row::id).filter(id -> id <= upTo).toList();
        List<Long> failed = rows.stream().map(Row::id).filter(id -> id > upTo).toList();
        if (!done.isEmpty()) {
            jdbc.sql("update outbox_events set status = 'PUBLISHED', published_at = now() where id in (:ids)")
                    .param("ids", done).update();
        }
        if (!failed.isEmpty()) {
            // The whole tail backs off together so later events do not overtake earlier ones.
            jdbc.sql("""
                    update outbox_events set attempt_count = attempt_count + 1,
                      next_attempt_at = now() + least(power(2, attempt_count) * 0.25, 5) * interval '1 second'
                    where id in (:ids)""").param("ids", failed).update();
        }
        return failed.isEmpty() && rows.size() == BATCH;
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    void purgePublished() {
        jdbc.sql("delete from outbox_events where status = 'PUBLISHED' and published_at < now() - interval '1 hour'")
                .update();
    }

    @PreDestroy
    void stop() {
        trigger.shutdown();
    }
}
