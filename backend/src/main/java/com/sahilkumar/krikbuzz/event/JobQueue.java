package com.sahilkumar.krikbuzz.event;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Durable background work in {@code ai_jobs}. Claiming takes a lease; if the worker dies the lease runs out and another
 * worker picks the job up. Handlers must therefore be idempotent.
 */
@Service
@RequiredArgsConstructor
public class JobQueue {

    public enum JobType { COMMENTARY, INNINGS_SUMMARY, WICKET_PUSH }

    public record Job(long id, String matchId, long ballSeq, String payload, int attemptCount) {
    }

    private final JdbcClient jdbc;

    public void enqueue(JobType type, String matchId, long ballSeq, String idempotencyKey, String payload) {
        jdbc.sql("""
                insert into ai_jobs (job_type, match_id, ball_seq, idempotency_key, payload)
                values (?, ?, ?, ?, ?) on conflict (idempotency_key) do nothing""")
                .params(type.name(), matchId, ballSeq, type.name() + ":" + idempotencyKey, payload).update();
    }

    /** Newest first: after an outage live commentary resumes at once and the backlog fills in behind it. */
    public List<Job> claim(JobType type, int limit, Duration lease) {
        return jdbc.sql("""
                update ai_jobs set status = 'RUNNING', attempt_count = attempt_count + 1,
                  lease_expires_at = now() + ? * interval '1 millisecond'
                where id in (
                  select id from ai_jobs where job_type = ?
                    and ((status = 'PENDING' and next_attempt_at <= now())
                      or (status = 'RUNNING' and lease_expires_at < now()))
                  order by ball_seq desc limit ? for update skip locked)
                returning id, match_id, ball_seq, payload, attempt_count""")
                .params(lease.toMillis(), type.name(), limit).query(Job.class).list();
    }

    public void finish(long jobId, boolean success) {
        jdbc.sql("update ai_jobs set status = ?, completed_at = now(), lease_expires_at = null where id = ?")
                .params(success ? "DONE" : "FAILED", jobId).update();
    }

    /** Exponential backoff from five seconds, capped at five minutes. */
    public void retryLater(Collection<Long> jobIds) {
        if (!jobIds.isEmpty()) {
            jdbc.sql("""
                    update ai_jobs set status = 'PENDING', lease_expires_at = null,
                      next_attempt_at = now() + least(5 * power(2, least(attempt_count, 10) - 1), 300) * interval '1 second'
                    where id in (:ids)""").param("ids", jobIds).update();
        }
    }

    /** Returns jobs untouched after a provider outage: the attempt is refunded because the job itself did nothing wrong. */
    public void release(Collection<Long> jobIds) {
        if (!jobIds.isEmpty()) {
            jdbc.sql("""
                    update ai_jobs set status = 'PENDING', lease_expires_at = null, attempt_count = greatest(attempt_count - 1, 0),
                      next_attempt_at = now() + interval '5 seconds' where id in (:ids)""").param("ids", jobIds).update();
        }
    }

    public int expireOlderThan(JobType type, Duration age) {
        return jdbc.sql("""
                update ai_jobs set status = 'EXPIRED', completed_at = now()
                where job_type = ? and status = 'PENDING' and created_at < now() - ? * interval '1 millisecond'""")
                .params(type.name(), age.toMillis()).update();
    }

    public void purgeFinished(Duration age) {
        jdbc.sql("""
                delete from ai_jobs where status in ('DONE', 'FAILED', 'EXPIRED')
                  and completed_at < now() - ? * interval '1 millisecond'""").param(age.toMillis()).update();
    }

    public long countPending() {
        return jdbc.sql("select count(*) from ai_jobs where status in ('PENDING', 'RUNNING')").query(Long.class).single();
    }
}
