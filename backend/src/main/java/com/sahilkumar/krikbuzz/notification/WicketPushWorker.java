package com.sahilkumar.krikbuzz.notification;

import com.sahilkumar.krikbuzz.ai.LlmJson;
import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import com.sahilkumar.krikbuzz.ball.repository.BallHistoryDao;
import com.sahilkumar.krikbuzz.ball.service.TemplateCommentary;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.Job;
import com.sahilkumar.krikbuzz.event.JobQueue.JobType;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends one Web Push per subscriber per wicket. */
@Slf4j
@Profile("simulator-test")
@Component
@ConditionalOnRole("ai-worker")
@RequiredArgsConstructor
public class WicketPushWorker {

    private static final Duration STALE_AFTER = Duration.ofSeconds(60);
    private static final int PAGE = 200;

    private final JobQueue jobs;
    private final PushSubscriptionStore subscriptions;
    private final BallHistoryDao history;
    private final TemplateCommentary template;
    private final SquadDirectory squads;
    private final WebPushSender sender;
    private final LlmJson json;
    private final Clock clock;

    @Scheduled(fixedDelay = 1000, scheduler = "aiScheduler")
    void tick() {
        jobs.claim(JobType.WICKET_PUSH, 5, Duration.ofMinutes(5)).forEach(job -> {
            if (sender.isConfigured()) {
                notifySubscribers(job);
            }
            jobs.finish(job.id(), true);
        });
    }

    private void notifySubscribers(Job job) {
        BallRow ball = history.page(job.matchId(), job.ballSeq() - 1, job.ballSeq(), 1).getFirst();
        if (ball.createdAt().isBefore(clock.instant().minus(STALE_AFTER))) {
            return; // a late wicket alert is worse than none
        }
        String payload = json.write(Map.of(
                "title", "Wicket! " + squads.team(ball.battingTeamId()).shortName() + " " + ball.scoreAfter() + "/" + ball.wicketsAfter(),
                "body", template.describe(ball) + " (simulated match)",
                "tag", job.matchId() + "-" + ball.seq(),
                "url", "/match/" + job.matchId()));
        long cursor = 0;
        List<PushSubscriptionStore.Subscription> page;
        do {
            page = subscriptions.page(job.matchId(), cursor, PAGE);
            for (PushSubscriptionStore.Subscription s : page) {
                cursor = s.id();
                send(s, ball.seq(), payload);
            }
        } while (page.size() == PAGE);
    }

    /** Claims before sending: a crash can lose an alert but can never repeat one. */
    private void send(PushSubscriptionStore.Subscription s, long seq, String payload) {
        if (!subscriptions.claim(s.id(), seq)) {
            return;
        }
        try {
            int status = sender.send(s, payload);
            if (status == 404 || status == 410) {
                subscriptions.deleteExpired(s.id());
            } else if (status >= 400) {
                log.warn("Push rejected subscriptionId={} status={}", s.id(), status);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Push failed subscriptionId={}: {}", s.id(), e.toString());
        }
    }
}
