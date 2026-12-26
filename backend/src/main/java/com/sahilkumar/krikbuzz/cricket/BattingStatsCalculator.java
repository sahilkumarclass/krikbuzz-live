package com.sahilkumar.krikbuzz.cricket;

/** What one delivery adds to the striker's line. */
public record BattingStatsCalculator(int runs, int ballsFaced, int fours, int sixes) {

    /** A no-ball counts as a ball faced; a wide does not. */
    public static BattingStatsCalculator forStriker(DeliveryOutcome o) {
        return new BattingStatsCalculator(o.batRuns(), o.extraType() == ExtraType.WIDE ? 0 : 1,
                o.batRuns() == 4 ? 1 : 0, o.batRuns() == 6 ? 1 : 0);
    }
}
