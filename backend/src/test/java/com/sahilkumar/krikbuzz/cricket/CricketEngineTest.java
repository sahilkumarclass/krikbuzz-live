package com.sahilkumar.krikbuzz.cricket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CricketEngineTest {

    private static final List<String> BATTERS = IntStream.rangeClosed(1, 11).mapToObj(i -> "bat" + i).toList();
    private static final List<String> BOWLERS = List.of("bowl1", "bowl2", "bowl3", "bowl4", "bowl5", "bowl6");

    private static InningsState open(int number, int overs, Integer target) {
        return InningsManager.open(number, overs, target, BATTERS, BOWLERS);
    }

    private static DeliveryResult play(InningsState s, DeliveryOutcome... balls) {
        DeliveryResult r = null;
        for (DeliveryOutcome o : balls) {
            r = CricketEngine.apply(s, o);
            s = r.stateAfter();
        }
        return r;
    }

    private static DeliveryOutcome[] dots(int n) {
        return IntStream.range(0, n).mapToObj(i -> DeliveryOutcome.runs(0)).toArray(DeliveryOutcome[]::new);
    }

    @Test
    void sixLegalBallsCompleteAnOverAndChangeTheBowlerAndStrike() {
        DeliveryResult r = play(open(1, 20, null), dots(6));
        assertThat(r.completedOver()).isEqualTo(new DeliveryResult.OverSummary(1, 0, 0, 6));
        assertThat(r.stateAfter().legalBalls()).isEqualTo(6);
        assertThat(r.stateAfter().overDeliveries()).isZero();
        assertThat(r.stateAfter().striker()).isEqualTo("bat2");
        assertThat(r.stateAfter().bowler()).isNotEqualTo(r.bowler());
    }

    @Test
    void widesAndNoBallsAddRunsButNoLegalBall() {
        DeliveryResult r = play(open(1, 20, null), DeliveryOutcome.wide(0), DeliveryOutcome.noBall(0));
        assertThat(r.stateAfter().runs()).isEqualTo(2);
        assertThat(r.stateAfter().extras()).isEqualTo(2);
        assertThat(r.stateAfter().legalBalls()).isZero();
        assertThat(r.legalBallNumber()).isNull();
        assertThat(r.deliveryNumber()).isEqualTo(2);
        // Five dots after two extras do not finish the over; the sixth does.
        assertThat(play(r.stateAfter(), dots(5)).completedOver()).isNull();
        assertThat(play(r.stateAfter(), dots(6)).completedOver().runs()).isEqualTo(2);
    }

    @Test
    void aWideStartsTheOver() {
        DeliveryResult r = play(open(1, 20, null), DeliveryOutcome.wide(0));
        assertThat(r.startsOver()).isTrue();
        assertThat(PredictionWindow.next(1, 0, r.stateAfter().overDeliveries(), 20, false)).contains(new PredictionWindow(1, 2));
    }

    @Test
    void strikeFollowsPhysicalRunsNotPenaltyRuns() {
        InningsState s = open(1, 20, null);
        assertThat(play(s, DeliveryOutcome.runs(1)).stateAfter().striker()).isEqualTo("bat2");
        assertThat(play(s, DeliveryOutcome.runs(2)).stateAfter().striker()).isEqualTo("bat1");
        assertThat(play(s, DeliveryOutcome.runs(3)).stateAfter().striker()).isEqualTo("bat2");
        assertThat(play(s, DeliveryOutcome.runs(4)).stateAfter().striker()).isEqualTo("bat1");
        assertThat(play(s, DeliveryOutcome.wide(0)).stateAfter().striker()).isEqualTo("bat1");
        assertThat(play(s, DeliveryOutcome.wide(1)).stateAfter().striker()).isEqualTo("bat2");
        assertThat(play(s, DeliveryOutcome.noBall(1)).stateAfter().striker()).isEqualTo("bat2");
        assertThat(play(s, DeliveryOutcome.bye(1)).stateAfter().striker()).isEqualTo("bat2");
        assertThat(play(s, DeliveryOutcome.legBye(2)).stateAfter().striker()).isEqualTo("bat1");
    }

    @Test
    void aSingleOffTheLastBallKeepsTheStriker() {
        DeliveryResult r = play(play(open(1, 20, null), dots(5)).stateAfter(), DeliveryOutcome.runs(1));
        assertThat(r.stateAfter().striker()).isEqualTo("bat1");
    }

    @Test
    void byesCountForTheTeamButNotBatterOrBowler() {
        for (DeliveryOutcome o : List.of(DeliveryOutcome.bye(4), DeliveryOutcome.legBye(4))) {
            assertThat(play(open(1, 20, null), o).stateAfter().runs()).isEqualTo(4);
            assertThat(BattingStatsCalculator.forStriker(o)).isEqualTo(new BattingStatsCalculator(0, 1, 0, 0));
            assertThat(BowlingStatsCalculator.forBowler(o)).isEqualTo(new BowlingStatsCalculator(1, 0, 0, 0, 0));
        }
    }

    @Test
    void battingAndBowlingFiguresPerDelivery() {
        assertThat(BattingStatsCalculator.forStriker(DeliveryOutcome.runs(6))).isEqualTo(new BattingStatsCalculator(6, 1, 0, 1));
        assertThat(BattingStatsCalculator.forStriker(DeliveryOutcome.wide(0)).ballsFaced()).isZero();
        assertThat(BattingStatsCalculator.forStriker(DeliveryOutcome.noBall(4))).isEqualTo(new BattingStatsCalculator(4, 1, 1, 0));
        assertThat(BowlingStatsCalculator.forBowler(DeliveryOutcome.wide(4))).isEqualTo(new BowlingStatsCalculator(0, 5, 0, 1, 0));
        assertThat(BowlingStatsCalculator.forBowler(DeliveryOutcome.noBall(6))).isEqualTo(new BowlingStatsCalculator(0, 7, 0, 0, 1));
        assertThat(BowlingStatsCalculator.forBowler(DeliveryOutcome.wicket(WicketType.BOWLED)).wickets()).isEqualTo(1);
        assertThat(BowlingStatsCalculator.forBowler(DeliveryOutcome.wicket(WicketType.RUN_OUT)).wickets()).isZero();
    }

    @Test
    void aWicketBringsInTheNextBatter() {
        DeliveryResult r = play(open(1, 20, null), DeliveryOutcome.wicket(WicketType.CAUGHT));
        assertThat(r.dismissed()).isEqualTo("bat1");
        assertThat(r.stateAfter().striker()).isEqualTo("bat3");
        assertThat(r.stateAfter().nonStriker()).isEqualTo("bat2");
        assertThat(r.stateAfter().wickets()).isEqualTo(1);
    }

    @Test
    void tenWicketsEndTheInnings() {
        DeliveryOutcome w = DeliveryOutcome.wicket(WicketType.BOWLED);
        DeliveryResult r = play(open(1, 20, null), w, w, w, w, w, w, w, w, w, w);
        assertThat(r.inningsEnd()).isEqualTo(InningsEnd.ALL_OUT);
        assertThatIllegalStateException().isThrownBy(() -> CricketEngine.apply(r.stateAfter(), w));
    }

    @Test
    void theInningsEndsAfterItsLastLegalBall() {
        assertThat(play(open(1, 2, null), dots(11)).inningsEnd()).isNull();
        assertThat(play(open(1, 2, null), dots(12)).inningsEnd()).isEqualTo(InningsEnd.OVERS_COMPLETE);
    }

    @Test
    void theChaseEndsTheMomentTheTargetIsReachedEvenOnAnExtra() {
        assertThat(InningsManager.targetFrom(9)).isEqualTo(10);
        InningsState nine = play(open(2, 20, 10), DeliveryOutcome.runs(6), DeliveryOutcome.runs(3)).stateAfter();
        assertThat(play(nine, DeliveryOutcome.wide(0)).inningsEnd()).isEqualTo(InningsEnd.TARGET_REACHED);
        assertThat(play(nine, DeliveryOutcome.runs(0)).inningsEnd()).isNull();
    }

    @Test
    void results() {
        assertThat(MatchResultCalculator.calculate(150, 151, 4).describe("A", "B")).isEqualTo("B won by 6 wickets");
        assertThat(MatchResultCalculator.calculate(150, 149, 9).describe("A", "B")).isEqualTo("A won by 1 run");
        assertThat(MatchResultCalculator.calculate(150, 150, 10).describe("A", "B")).isEqualTo("Match tied");
    }

    @Test
    void ratesUseBallsNotDecimalOvers() {
        assertThat(OverManager.notation(75)).isEqualTo("12.3");
        assertThat(ScoreCalculator.runRate(105, 75)).isEqualTo(8.4);
        assertThat(ScoreCalculator.runRate(0, 0)).isZero();
        assertThat(ScoreCalculator.requiredRunRate(185, 148, 100, 20)).isEqualTo(11.1);
        assertThat(ScoreCalculator.requiredRunRate(null, 10, 6, 20)).isNull();
        assertThat(ScoreCalculator.requiredRunRate(100, 100, 60, 20)).isNull();
        assertThat(ScoreCalculator.strikeRate(67, 42)).isEqualTo(159.52);
    }

    @Test
    void impossibleDeliveriesAreRejected() {
        for (DeliveryOutcome bad : List.of(
                new DeliveryOutcome(5, 0, null, null), new DeliveryOutcome(0, 1, null, null),
                new DeliveryOutcome(4, 1, ExtraType.WIDE, null), new DeliveryOutcome(1, 1, ExtraType.BYE, null),
                new DeliveryOutcome(0, 0, ExtraType.LEG_BYE, null), new DeliveryOutcome(4, 0, null, WicketType.BOWLED),
                new DeliveryOutcome(0, 1, ExtraType.NO_BALL, WicketType.BOWLED))) {
            assertThatIllegalArgumentException().isThrownBy(() -> CricketEngine.apply(open(1, 20, null), bad));
        }
    }
}
