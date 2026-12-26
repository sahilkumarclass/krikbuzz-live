package com.sahilkumar.krikbuzz.ai.commentary;

import com.sahilkumar.krikbuzz.ai.LlmGateway;
import com.sahilkumar.krikbuzz.ai.LlmGateway.UseCase;
import com.sahilkumar.krikbuzz.common.Exceptions.AiUnavailableException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.Job;
import com.sahilkumar.krikbuzz.event.JobQueue.JobType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Turns pending commentary jobs into AI lines, one paced batch at a time. */
@Slf4j
@Profile("simulator-test")
@Component
@ConditionalOnRole("ai-worker")
public class CommentaryWorker {

    private static final Duration LEASE = Duration.ofMinutes(2);

    private final JobQueue jobs;
    private final CommentaryStore store;
    private final CommentaryWriter writer;
    private final LlmGateway llm;
    private final AppProperties.Ai.Commentary config;
    private long nextRunNanos = System.nanoTime();

    public CommentaryWorker(JobQueue jobs, CommentaryStore store, CommentaryWriter writer, LlmGateway llm,
                            AppProperties props) {
        this.jobs = jobs;
        this.store = store;
        this.writer = writer;
        this.llm = llm;
        this.config = props.ai().commentary();
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiScheduler")
    void tick() {
        if (System.nanoTime() - nextRunNanos < 0 || !llm.isAvailable(UseCase.COMMENTARY)) {
            return;
        }
        if (runBatch()) {
            nextRunNanos = System.nanoTime() + config.pacedIntervalMs() * 1_000_000;
        }
    }

    /** @return whether a model request was spent */
    boolean runBatch() {
        List<Job> batch = jobs.claim(JobType.COMMENTARY, config.maxBatch(), LEASE);
        batch.stream().collect(Collectors.groupingBy(Job::matchId)).forEach(this::process);
        return !batch.isEmpty();
    }

    private void process(String matchId, List<Job> batch) {
        Map<Long, String> lines;
        try {
            lines = writer.write(store.facts(matchId, batch.stream().map(Job::ballSeq).toList()));
        } catch (AiUnavailableException e) {
            jobs.release(batch.stream().map(Job::id).toList());
            return;
        }
        List<Long> retry = new ArrayList<>();
        for (Job job : batch) {
            String line = lines.get(job.ballSeq());
            if (line != null) {
                store.save(job, line);
            } else if (job.attemptCount() >= config.maxAttempts()) {
                store.giveUp(job);
            } else {
                retry.add(job.id());
            }
        }
        jobs.retryLater(retry);
        log.info("Commentary batch matchId={} balls={} accepted={} retrying={}", matchId, batch.size(), lines.size(), retry.size());
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    void housekeeping() {
        int expired = jobs.expireOlderThan(JobType.COMMENTARY, Duration.ofHours(config.maxAgeHours()));
        if (expired > 0) {
            log.info("Expired {} commentary jobs; those balls keep their template line", expired);
        }
        jobs.purgeFinished(Duration.ofDays(3));
    }
}
