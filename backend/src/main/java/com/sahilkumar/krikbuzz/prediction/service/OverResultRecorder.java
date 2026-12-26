package com.sahilkumar.krikbuzz.prediction.service;

import com.sahilkumar.krikbuzz.cricket.DeliveryResult;
import com.sahilkumar.krikbuzz.cricket.InningsState;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes settlement work in the ball's transaction. Points are awarded later by {@link SettlementService}. */
@Component
@RequiredArgsConstructor
public class OverResultRecorder {

    public record OverClosed() {
    }

    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Innings innings, DeliveryResult r) {
        InningsState after = r.stateAfter();
        if (r.completedOver() != null) {
            insert(innings, r.overNumber(), r.completedOver().runs(), r.completedOver().wickets(), 6);
        } else if (r.inningsCompleted()) {
            insert(innings, r.overNumber(), after.overRuns(), after.overWickets(), after.legalBalls() % 6);
        }
        if (r.inningsCompleted()) {
            // Overs that will never be bowled. Safe here: submissions need the match lock this transaction holds.
            jdbc.sql("""
                    update predictions set status = 'VOID', settled_at = now()
                    where match_id = ? and cycle_id = ? and innings_number = ? and over_number > ? and status = 'PENDING'""")
                    .params(innings.getMatchId(), innings.getCycleId(), innings.getInningsNumber(), r.overNumber())
                    .update();
        }
    }

    private void insert(Innings i, int over, int runs, int wickets, int legalBalls) {
        jdbc.sql("""
                insert into over_results (match_id, cycle_id, innings_number, over_number, runs, wickets, legal_balls)
                values (?, ?, ?, ?, ?, ?, ?) on conflict do nothing""")
                .params(i.getMatchId(), i.getCycleId(), i.getInningsNumber(), over, runs, wickets, legalBalls).update();
        events.publishEvent(new OverClosed());
    }
}
