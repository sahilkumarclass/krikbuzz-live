package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Receipt;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Trigger;
import com.sahilkumar.krikbuzz.ball.service.BallReplayService;
import com.sahilkumar.krikbuzz.cricket.DeliveryOutcome;
import com.sahilkumar.krikbuzz.cricket.WicketType;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.MatchSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DeliveryIT extends IntegrationTest {

    @Autowired BallReplayService replay;

    @Test
    void concurrentDeliveriesGetUniqueGaplessSequences() throws Exception {
        long before = replay.latestSeq(MATCH);
        List<BallEvent> balls = race(40, this::bowlRandom);
        assertThat(balls.stream().map(BallEvent::seq).sorted().toList())
                .containsExactlyElementsOf(LongStream.rangeClosed(before + 1, before + 40).boxed().toList());
        assertThat(replay.page(MATCH, before, Long.MAX_VALUE)).extracting(BallEvent::seq)
                .containsExactlyElementsOf(LongStream.rangeClosed(before + 1, before + 40).boxed().toList());
    }

    @Test
    void competingSchedulersBowlADueBallOnlyOnce() throws Exception {
        bowlRandom();
        jdbc.sql("update matches set next_delivery_at = now() - interval '1 second' where id = ?").param(MATCH).update();
        List<Receipt> receipts = race(10, () -> deliveries.deliver(MATCH, Trigger.SCHEDULED));
        assertThat(receipts.stream().map(Receipt::ball).filter(Objects::nonNull)).hasSize(1);
    }

    @Test
    void aFailedDeliveryLeavesNoTraceAndNoGap() {
        long before = bowlRandom().seq();
        generator.broken = true;
        assertThatThrownBy(this::bowlRandom).hasMessage("scripted failure");
        generator.broken = false;
        assertThat(bowlRandom().seq()).isEqualTo(before + 1);
    }

    @Test
    void everyBallCommitsWithItsOutboxEventAndCommentaryJob() {
        long seq = bowl(DeliveryOutcome.runs(1)).seq();
        assertThat(count("select count(*) from outbox_events where event_key = ?", "ball:demo:" + seq)).isEqualTo(1);
        assertThat(count("select count(*) from ai_jobs where idempotency_key = ?", "COMMENTARY:demo:" + seq)).isEqualTo(1);
    }

    @Test
    void aWholeMatchIsConsistentAndTheNextOneContinuesTheSequence() {
        finishMatch();
        MatchSnapshot done = snapshot();
        assertThat(done.summary().status()).isEqualTo("COMPLETED");
        assertThat(done.summary().result()).isNotBlank();
        assertThat(done.summary().predictionOpen()).isFalse();
        for (InningsCard i : done.innings()) {
            assertThat(i.batting().stream().mapToInt(InningsCard.Batter::runs).sum() + i.extras()).isEqualTo(i.runs());
            assertThat(i.bowling().stream().mapToInt(InningsCard.Bowler::legalBalls).sum()).isEqualTo(i.legalBalls());
            assertThat(count("""
                    select sum(b.total_runs) from balls b join innings i on i.id = b.innings_id
                    where i.cycle_id = ? and i.innings_number = ?""", done.summary().cycleId(), i.number())).isEqualTo(i.runs());
        }
        assertThat(done.innings().get(1).target()).isEqualTo(done.innings().get(0).runs() + 1);

        BallEvent next = bowlRandom();
        assertThat(next.seq()).isEqualTo(done.summary().latestSeq() + 1);
        assertThat(next.cycleId()).isGreaterThan(done.summary().cycleId());
        assertThat(next.innings()).isEqualTo(1);
        assertThat(next.battingTeamId()).isNotEqualTo(done.innings().get(0).battingTeam().id());
    }

    @Test
    void replayedEventsEqualTheOnesFirstPublished() {
        finishMatch();
        long since = replay.latestSeq(MATCH);
        List<BallEvent> live = new ArrayList<>(List.of(bowl(DeliveryOutcome.wide(1)), bowl(DeliveryOutcome.runs(4)),
                bowl(DeliveryOutcome.wicket(WicketType.CAUGHT)), bowl(DeliveryOutcome.legBye(1))));
        assertThat(replay.page(MATCH, since, Long.MAX_VALUE)).isEqualTo(live);
    }
}
