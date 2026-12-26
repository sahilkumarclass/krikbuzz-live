package com.sahilkumar.krikbuzz.cricket;

import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * Immutable input to the engine. An over has started once {@code overDeliveries > 0}, even if only a wide was bowled.
 *
 * @param nextBatterIndex index in {@code battingOrder} of the next player to come in
 * @param bowlerBalls     legal balls bowled so far by each eligible bowler, in selection order
 */
@Builder(toBuilder = true)
public record InningsState(
        int inningsNumber, int maxOvers, Integer target,
        int runs, int wickets, int legalBalls, int extras,
        String striker, String nonStriker, String bowler,
        int overDeliveries, int overRuns, int overWickets,
        List<String> battingOrder, int nextBatterIndex, Map<String, Integer> bowlerBalls) {

    public int maxLegalBalls() {
        return maxOvers * OverManager.BALLS_PER_OVER;
    }
}
