package com.sahilkumar.krikbuzz.ai.summary;

import com.sahilkumar.krikbuzz.ai.LlmGateway;
import com.sahilkumar.krikbuzz.ai.LlmGateway.UseCase;
import com.sahilkumar.krikbuzz.ai.summary.InningsSummaryWriter.Written;
import com.sahilkumar.krikbuzz.common.Exceptions.AiUnavailableException;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.Job;
import com.sahilkumar.krikbuzz.event.JobQueue.JobType;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Profile("simulator-test")
@Component
@ConditionalOnRole("ai-worker")
@RequiredArgsConstructor
public class InningsSummaryWorker {

    private static final int MAX_ATTEMPTS = 5;

    private final JobQueue jobs;
    private final InningsSummaryService summaries;
    private final InningsSummaryWriter writer;
    private final LlmGateway llm;

    @Scheduled(fixedDelay = 2000, scheduler = "aiScheduler")
    void tick() {
        jobs.claim(JobType.INNINGS_SUMMARY, 2, Duration.ofMinutes(2)).forEach(this::process);
    }

    void process(Job job) {
        long inningsId = Long.parseLong(job.payload());
        InningsFacts facts = summaries.facts(inningsId);
        Optional<Written> written = Optional.empty();
        boolean configured = llm.isConfigured(UseCase.SUMMARY);
        if (configured) {
            try {
                written = writer.write(facts);
            } catch (AiUnavailableException e) {
                log.info("Summary deferred inningsId={} attempt={}", inningsId, job.attemptCount());
            }
        }
        if (written.isEmpty() && configured && job.attemptCount() < MAX_ATTEMPTS) {
            jobs.retryLater(List.of(job.id()));
            return;
        }
        summaries.save(job.matchId(), inningsId, written.orElseGet(() -> InningsSummaryWriter.template(facts)),
                written.isPresent() ? "AI" : "TEMPLATE");
        jobs.finish(job.id(), true);
    }
}
