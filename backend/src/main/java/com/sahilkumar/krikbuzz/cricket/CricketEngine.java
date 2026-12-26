package com.sahilkumar.krikbuzz.cricket;

import com.sahilkumar.krikbuzz.cricket.DeliveryResult.OverSummary;
import java.util.LinkedHashMap;
import java.util.Map;

/** Applies one delivery to an innings. Pure: no I/O, no clock, no randomness. */
public final class CricketEngine {

    private CricketEngine() {
    }

    public static DeliveryResult apply(InningsState s, DeliveryOutcome o) {
        DeliveryValidator.validate(o);
        if (InningsManager.endOf(s.runs(), s.wickets(), s.legalBalls(), s) != null) {
            throw new IllegalStateException("Innings already complete");
        }

        int runs = s.runs() + o.totalRuns();
        int wickets = s.wickets() + (o.isWicket() ? 1 : 0);
        int legalBalls = s.legalBalls() + (o.isLegal() ? 1 : 0);
        int overNumber = OverManager.currentOver(s.legalBalls());
        int deliveryNumber = s.overDeliveries() + 1;
        int overRuns = s.overRuns() + o.totalRuns();
        int overWickets = s.overWickets() + (o.isWicket() ? 1 : 0);
        boolean overCompleted = o.isLegal() && legalBalls % OverManager.BALLS_PER_OVER == 0;
        InningsEnd end = InningsManager.endOf(runs, wickets, legalBalls, s);

        Map<String, Integer> bowlerBalls = new LinkedHashMap<>(s.bowlerBalls());
        if (o.isLegal()) {
            bowlerBalls.merge(s.bowler(), 1, Integer::sum);
        }

        InningsState.InningsStateBuilder next = s.toBuilder()
                .runs(runs).wickets(wickets).legalBalls(legalBalls).extras(s.extras() + o.extraRuns())
                .bowlerBalls(bowlerBalls)
                .overDeliveries(overCompleted ? 0 : deliveryNumber)
                .overRuns(overCompleted ? 0 : overRuns)
                .overWickets(overCompleted ? 0 : overWickets);

        String striker = s.striker();
        if (o.isWicket()) {
            boolean batterLeft = s.nextBatterIndex() < s.battingOrder().size();
            striker = batterLeft ? s.battingOrder().get(s.nextBatterIndex()) : null;
            next.nextBatterIndex(s.nextBatterIndex() + 1);
        }
        boolean swap = StrikeManager.swaps(o, overCompleted);
        next.striker(swap ? s.nonStriker() : striker).nonStriker(swap ? striker : s.nonStriker());
        if (overCompleted && end == null) {
            next.bowler(OverManager.nextBowler(bowlerBalls, s.bowler(), s.maxOvers()));
        }

        return new DeliveryResult(o, s.striker(), s.nonStriker(), s.bowler(), o.isWicket() ? s.striker() : null,
                overNumber, deliveryNumber, o.isLegal() ? legalBalls : null,
                overCompleted ? new OverSummary(overNumber, overRuns, overWickets, 6) : null,
                end, next.build());
    }
}
