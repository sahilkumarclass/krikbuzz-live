package com.sahilkumar.krikbuzz.cricket;

public final class ScoreCalculator {

    private ScoreCalculator() {
    }

    public static double runRate(int runs, int legalBalls) {
        return legalBalls == 0 ? 0.0 : round2(runs * 6.0 / legalBalls);
    }

    /** Null when there is nothing left to chase or no ball left to chase it with. */
    public static Double requiredRunRate(Integer target, int runs, int legalBalls, int maxOvers) {
        if (target == null) {
            return null;
        }
        int ballsLeft = maxOvers * OverManager.BALLS_PER_OVER - legalBalls;
        int needed = target - runs;
        return needed <= 0 || ballsLeft <= 0 ? null : round2(needed * 6.0 / ballsLeft);
    }

    public static double strikeRate(int runs, int balls) {
        return balls == 0 ? 0.0 : round2(runs * 100.0 / balls);
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
