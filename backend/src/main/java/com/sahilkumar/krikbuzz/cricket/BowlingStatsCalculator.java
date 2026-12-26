package com.sahilkumar.krikbuzz.cricket;

/** What one delivery adds to the bowler's line. Byes and leg byes are not charged to the bowler. */
public record BowlingStatsCalculator(int legalBalls, int runsConceded, int wickets, int wides, int noBalls) {

    public static BowlingStatsCalculator forBowler(DeliveryOutcome o) {
        boolean charged = o.extraType() == null || o.extraType().chargedToBowler();
        return new BowlingStatsCalculator(
                o.isLegal() ? 1 : 0,
                o.batRuns() + (charged ? o.extraRuns() : 0),
                o.isWicket() && o.wicketType().creditedToBowler() ? 1 : 0,
                o.extraType() == ExtraType.WIDE ? 1 : 0,
                o.extraType() == ExtraType.NO_BALL ? 1 : 0);
    }
}
