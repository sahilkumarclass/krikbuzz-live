package com.sahilkumar.krikbuzz.cricket;

/**
 * What happened on one delivery. {@code extraRuns} includes the one-run penalty for wides and no-balls.
 */
public record DeliveryOutcome(int batRuns, int extraRuns, ExtraType extraType, WicketType wicketType) {

    public static DeliveryOutcome runs(int batRuns) {
        return new DeliveryOutcome(batRuns, 0, null, null);
    }

    public static DeliveryOutcome wicket(WicketType type) {
        return new DeliveryOutcome(0, 0, null, type);
    }

    /** @param completedRuns runs in addition to the one-run penalty */
    public static DeliveryOutcome wide(int completedRuns) {
        return new DeliveryOutcome(0, 1 + completedRuns, ExtraType.WIDE, null);
    }

    public static DeliveryOutcome noBall(int batRuns) {
        return new DeliveryOutcome(batRuns, 1, ExtraType.NO_BALL, null);
    }

    public static DeliveryOutcome bye(int runs) {
        return new DeliveryOutcome(0, runs, ExtraType.BYE, null);
    }

    public static DeliveryOutcome legBye(int runs) {
        return new DeliveryOutcome(0, runs, ExtraType.LEG_BYE, null);
    }

    public boolean isLegal() {
        return extraType == null || extraType.isLegal();
    }

    public boolean isWicket() {
        return wicketType != null;
    }

    public int totalRuns() {
        return batRuns + extraRuns;
    }
}
