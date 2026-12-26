package com.sahilkumar.krikbuzz.cricket;

import java.util.Comparator;
import java.util.Map;

public final class OverManager {

    public static final int BALLS_PER_OVER = 6;

    private OverManager() {
    }

    /** Cricket notation: completed overs, a dot, balls bowled in the current over. Never a decimal number. */
    public static String notation(int legalBalls) {
        return legalBalls / BALLS_PER_OVER + "." + legalBalls % BALLS_PER_OVER;
    }

    /** One-based number of the over the next delivery will belong to. */
    public static int currentOver(int legalBalls) {
        return legalBalls / BALLS_PER_OVER + 1;
    }

    /**
     * Picks who bowls the next over: never the same bowler twice running, never past the quota.
     * Choosing the least-used bowler guarantees the quota always works out with five or more bowlers.
     */
    public static String nextBowler(Map<String, Integer> bowlerBalls, String justBowled, int maxOvers) {
        int quota = Math.max(1, (maxOvers + 4) / 5) * BALLS_PER_OVER;
        return bowlerBalls.entrySet().stream()
                .filter(e -> !e.getKey().equals(justBowled) && e.getValue() < quota)
                .min(Comparator.comparingInt(Map.Entry::getValue))
                .map(Map.Entry::getKey)
                .orElseThrow(() -> new IllegalStateException("No eligible bowler"));
    }
}
