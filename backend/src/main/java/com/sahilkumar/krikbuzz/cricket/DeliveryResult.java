package com.sahilkumar.krikbuzz.cricket;

/**
 * Everything persistence and events need to know about an applied delivery.
 *
 * @param overNumber       one-based over the ball belongs to
 * @param deliveryNumber   position in the over counting wides and no-balls
 * @param legalBallNumber  legal ball number within the innings, or null for wides/no-balls
 * @param completedOver    the over this ball closed (six legal balls), or null
 * @param inningsEnd       why the innings ended, or null if it continues
 */
public record DeliveryResult(
        DeliveryOutcome outcome, String striker, String nonStriker, String bowler, String dismissed,
        int overNumber, int deliveryNumber, Integer legalBallNumber,
        OverSummary completedOver, InningsEnd inningsEnd, InningsState stateAfter) {

    public record OverSummary(int overNumber, int runs, int wickets, int legalBalls) {
    }

    public boolean startsOver() {
        return deliveryNumber == 1;
    }

    public boolean inningsCompleted() {
        return inningsEnd != null;
    }
}
