package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.Job;
import com.sahilkumar.krikbuzz.event.JobQueue.JobType;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

class BackgroundWorkIT extends IntegrationTest {

    @Autowired JobQueue jobs;
    @Autowired RedisConnectionFactory redisFactory;

    /** A row nobody announced is what a crash between commit and dispatch leaves behind. */
    @Test
    void thePollerPublishesOrphanedOutboxRowsInOrder() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        RedisMessageListenerContainer listener = new RedisMessageListenerContainer();
        listener.setConnectionFactory(redisFactory);
        listener.addMessageListener((m, p) -> received.add(new String(m.getBody())), new ChannelTopic("match:orphan:events"));
        listener.setTaskExecutor(Runnable::run);
        listener.afterPropertiesSet();
        listener.start();
        try {
            for (int i = 1; i <= 5; i++) {
                jdbc.sql("insert into outbox_events (aggregate_id, event_type, event_key, payload) values ('orphan', 'MATCH_COMPLETED', ?, ?)")
                        .params("orphan:" + i, String.valueOf(i)).update();
            }
            for (int i = 1; i <= 5; i++) {
                assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(String.valueOf(i));
            }
        } finally {
            listener.destroy();
        }
        Awaitility.await().until(() -> count(
                "select count(*) from outbox_events where aggregate_id = 'orphan' and status = 'PUBLISHED'") == 5);
    }

    @Test
    void aCrashedWorkersJobComesBackAfterItsLeaseAndIsNeverHeldTwice() throws Exception {
        // INNINGS_SUMMARY and COMMENTARY have live workers in this context, so expiry is exercised on rows with a future retry.
        long seq = bowlRandom().seq();
        jdbc.sql("delete from ai_jobs where job_type = 'WICKET_PUSH'").update();
        jobs.enqueue(JobType.WICKET_PUSH, MATCH, seq, "lease-test", "{}");
        jobs.enqueue(JobType.WICKET_PUSH, MATCH, seq, "lease-test", "{}");
        assertThat(count("select count(*) from ai_jobs where idempotency_key = 'WICKET_PUSH:lease-test'")).isEqualTo(1);
        jdbc.sql("""
                update ai_jobs set status = 'RUNNING', attempt_count = 1, lease_expires_at = now() + interval '1 hour'
                where idempotency_key = 'WICKET_PUSH:lease-test'""").update();
        assertThat(jobs.claim(JobType.WICKET_PUSH, 10, Duration.ofMinutes(1))).isEmpty();

        jdbc.sql("update ai_jobs set lease_expires_at = now() - interval '1 second' where idempotency_key = 'WICKET_PUSH:lease-test'").update();
        List<List<Job>> claims = race(6, () -> jobs.claim(JobType.WICKET_PUSH, 10, Duration.ofMinutes(1)));
        assertThat(claims.stream().mapToInt(List::size).sum()).isLessThanOrEqualTo(1); // the live worker may win instead
        assertThat(count("select attempt_count from ai_jobs where idempotency_key = 'WICKET_PUSH:lease-test'")).isEqualTo(2);
    }
}
