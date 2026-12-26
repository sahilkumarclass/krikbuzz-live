package com.sahilkumar.krikbuzz.cricket;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.cricket.BallGenerator.Kind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Plays hundreds of random innings and checks the bookkeeping that must hold in every one of them. */
class SimulatedInningsTest {

    private static final Map<Kind, Integer> WEIGHTS = new EnumMap<>(Map.of(Kind.DOT, 325, Kind.SINGLE, 330, Kind.DOUBLE, 70,
            Kind.TRIPLE, 6, Kind.FOUR, 110, Kind.SIX, 50, Kind.WICKET, 48, Kind.WIDE, 30, Kind.NO_BALL, 6, Kind.BYE, 25));

    private static List<DeliveryResult> play(long seed, Integer target) {
        BallGenerator generator = new BallGenerator(new Random(seed), WEIGHTS);
        InningsState s = InningsManager.open(1, 20, target, IntStream.range(0, 11).mapToObj(i -> "b" + i).toList(),
                List.of("w1", "w2", "w3", "w4", "w5"));
        List<DeliveryResult> all = new ArrayList<>();
        do {
            DeliveryResult r = CricketEngine.apply(s, generator.next());
            all.add(r);
            s = r.stateAfter();
        } while (!all.getLast().inningsCompleted());
        return all;
    }

    @Test
    void invariantsHoldForEveryInnings() {
        for (long seed = 1; seed <= 500; seed++) {
            List<DeliveryResult> balls = play(seed, seed % 2 == 0 ? null : 150);
            InningsState end = balls.getLast().stateAfter();
            assertThat(balls.stream().mapToInt(b -> b.outcome().totalRuns()).sum()).isEqualTo(end.runs());
            assertThat(balls.stream().filter(b -> b.outcome().isLegal()).count()).isEqualTo(end.legalBalls());
            assertThat(balls.stream().filter(b -> b.outcome().isWicket()).count()).isEqualTo(end.wickets());
            assertThat(end.legalBalls()).isLessThanOrEqualTo(120);
            assertThat(end.wickets()).isLessThanOrEqualTo(10);
            assertThat(end.bowlerBalls().values()).allMatch(n -> n <= 24, "bowler quota");
            assertThat(end.bowlerBalls().values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(end.legalBalls());
            assertThat(balls.stream().map(DeliveryResult::completedOver).filter(o -> o != null).mapToInt(o -> o.runs()).sum()
                    + end.overRuns()).isEqualTo(end.runs());
            for (int i = 1; i < balls.size(); i++) {
                DeliveryResult prev = balls.get(i - 1);
                DeliveryResult now = balls.get(i);
                assertThat(now.striker()).isNotEqualTo(now.nonStriker());
                if (now.startsOver()) {
                    assertThat(now.bowler()).isNotEqualTo(prev.bowler());
                } else {
                    assertThat(now.bowler()).isEqualTo(prev.bowler());
                }
            }
        }
    }

    @Test
    void theSameSeedReplaysTheSameMatch() {
        assertThat(play(42, null)).isEqualTo(play(42, null)).isNotEqualTo(play(43, null));
    }

    @Test
    void scoresAreBelievableForT20() {
        double average = IntStream.range(0, 400).map(i -> play(i, null).getLast().stateAfter().runs()).average().orElseThrow();
        assertThat(average).isBetween(130.0, 190.0);
    }
}
