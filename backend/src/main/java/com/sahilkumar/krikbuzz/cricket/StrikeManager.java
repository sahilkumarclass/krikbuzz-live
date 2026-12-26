package com.sahilkumar.krikbuzz.cricket;

public final class StrikeManager {

    private StrikeManager() {
    }

    /** Runs the batters physically completed. Penalty runs do not move them; 4s and 6s are even, so need no special case. */
    static int physicalRuns(DeliveryOutcome o) {
        if (o.extraType() == null || o.extraType() == ExtraType.NO_BALL) {
            return o.batRuns();
        }
        return o.extraType() == ExtraType.WIDE ? o.extraRuns() - 1 : o.extraRuns();
    }

    /** Odd runs swap the batters; the end of an over swaps them again. */
    public static boolean swaps(DeliveryOutcome o, boolean overCompleted) {
        return (physicalRuns(o) % 2 == 1) != overCompleted;
    }
}
