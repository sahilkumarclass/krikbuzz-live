package com.sahilkumar.krikbuzz.prediction.service;

import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.OutboxService;
import com.sahilkumar.krikbuzz.leaderboard.LeaderboardService;
import com.sahilkumar.krikbuzz.prediction.Bucket;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settles one closed over per transaction. The over_results row moves PENDING to SETTLED in the same commit as the
 * points, and is skipped once moved, so repeating a settlement cannot award anything twice.
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    private record OverRow(long id, String matchId, long cycleId, int innings, int over, int runs, int legalBalls) {
    }

    private final JdbcClient jdbc;
    private final OutboxService outbox;
    private final LeaderboardService leaderboard;
    private final MeterRegistry metrics;

    /** @return the match whose over was settled, or empty when nothing is waiting */
    @Transactional
    public Optional<String> settleNext() {
        Optional<OverRow> next = jdbc.sql("""
                select id, match_id, cycle_id, innings_number as innings, over_number as over, runs, legal_balls
                from over_results where status = 'PENDING' order by id limit 1 for update skip locked""")
                .query(OverRow.class).optional();
        next.ifPresent(this::settle);
        return next.map(OverRow::matchId);
    }

    private void settle(OverRow over) {
        // Overs cut short by the end of an innings are void: fewer than six balls is not a fair result.
        boolean complete = over.legalBalls() == 6;
        int settled = complete ? award(over) : voidPredictions(over);
        jdbc.sql("update over_results set status = ?, settled_at = now() where id = ?")
                .params(complete ? "SETTLED" : "VOID", over.id()).update();
        if (complete && settled > 0) {
            metrics.counter("prediction_settlements").increment(settled);
            outbox.enqueue(over.matchId(), EventType.LEADERBOARD, over.matchId() + ":" + over.id(),
                    OutboxService.body(EventType.LEADERBOARD, over.matchId(), "innings", over.innings(), "over", over.over(),
                            "actualRuns", over.runs(), "actualBucket", Bucket.ofRuns(over.runs()).label,
                            "entries", leaderboard.topFromDatabase(over.matchId(), LeaderboardService.BROADCAST_SIZE)));
        }
    }

    private int award(OverRow over) {
        Bucket actual = Bucket.ofRuns(over.runs());
        // One prediction per user per over, so the upserted row count is the number of settled predictions.
        return jdbc.sql("""
                with settled as (
                  update predictions set status = 'SETTLED', settled_at = now(), actual_runs = :runs, actual_bucket = :actual,
                    points = case bucket when '0-5' then :low when '6-10' then :mid else :high end
                  where match_id = :match and cycle_id = :cycle and innings_number = :innings and over_number = :over
                    and status = 'PENDING'
                  returning user_id, points)
                insert into leaderboard as l (match_id, user_id, total_points, correct_predictions, near_predictions, total_predictions)
                select :match, user_id, points, (points = 10)::int, (points = 3)::int, 1 from settled
                on conflict (match_id, user_id) do update set
                  total_points = l.total_points + excluded.total_points,
                  correct_predictions = l.correct_predictions + excluded.correct_predictions,
                  near_predictions = l.near_predictions + excluded.near_predictions,
                  total_predictions = l.total_predictions + 1, updated_at = now()""")
                .param("runs", over.runs()).param("actual", actual.label)
                .param("low", Bucket.LOW.pointsFor(actual)).param("mid", Bucket.MID.pointsFor(actual))
                .param("high", Bucket.HIGH.pointsFor(actual))
                .param("match", over.matchId()).param("cycle", over.cycleId())
                .param("innings", over.innings()).param("over", over.over()).update();
    }

    private int voidPredictions(OverRow over) {
        return jdbc.sql("""
                update predictions set status = 'VOID', settled_at = now()
                where match_id = ? and cycle_id = ? and innings_number = ? and over_number = ? and status = 'PENDING'""")
                .params(over.matchId(), over.cycleId(), over.innings(), over.over()).update();
    }
}
