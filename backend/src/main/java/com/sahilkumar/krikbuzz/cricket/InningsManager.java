package com.sahilkumar.krikbuzz.cricket;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class InningsManager {

    private static final int MAX_WICKETS = 10;

    private InningsManager() {
    }

    public static InningsState open(int inningsNumber, int maxOvers, Integer target,
                                    List<String> battingOrder, List<String> bowlers) {
        Map<String, Integer> balls = new LinkedHashMap<>();
        bowlers.forEach(b -> balls.put(b, 0));
        return InningsState.builder()
                .inningsNumber(inningsNumber).maxOvers(maxOvers).target(target)
                .striker(battingOrder.get(0)).nonStriker(battingOrder.get(1)).nextBatterIndex(2)
                .battingOrder(battingOrder).bowlerBalls(balls)
                .bowler(OverManager.nextBowler(balls, null, maxOvers))
                .build();
    }

    public static int targetFrom(int firstInningsRuns) {
        return firstInningsRuns + 1;
    }

    static InningsEnd endOf(int runs, int wickets, int legalBalls, InningsState s) {
        if (s.target() != null && runs >= s.target()) {
            return InningsEnd.TARGET_REACHED;
        }
        if (wickets >= Math.min(MAX_WICKETS, s.battingOrder().size() - 1)) {
            return InningsEnd.ALL_OUT;
        }
        return legalBalls >= s.maxLegalBalls() ? InningsEnd.OVERS_COMPLETE : null;
    }
}
