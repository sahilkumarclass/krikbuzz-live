package com.sahilkumar.krikbuzz.cricket;

import java.util.EnumMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/** Weighted random deliveries. The same seed produces the same match. */
public final class BallGenerator implements DeliveryGenerator {

    public enum Kind { DOT, SINGLE, DOUBLE, TRIPLE, FOUR, SIX, WICKET, WIDE, NO_BALL, BYE, LEG_BYE }

    private static final int[] NO_BALL_BAT_RUNS = {0, 0, 1, 1, 2, 4, 6};
    private static final int[] BYE_RUNS = {1, 1, 1, 2, 4};
    /** Bowled, caught, lbw, stumped and run out, roughly in T20 proportions. */
    private static final WicketType[] WICKETS = {
            WicketType.CAUGHT, WicketType.CAUGHT, WicketType.CAUGHT, WicketType.CAUGHT, WicketType.CAUGHT, WicketType.CAUGHT,
            WicketType.BOWLED, WicketType.BOWLED, WicketType.LBW, WicketType.RUN_OUT, WicketType.STUMPED};

    private final RandomGenerator random;
    private final Map<Kind, Integer> weights;
    private final int totalWeight;

    public BallGenerator(RandomGenerator random, Map<Kind, Integer> weights) {
        this.random = random;
        this.weights = new EnumMap<>(weights);
        this.totalWeight = weights.values().stream().mapToInt(Integer::intValue).sum();
        if (totalWeight <= 0 || weights.values().stream().anyMatch(w -> w < 0)) {
            throw new IllegalArgumentException("Delivery weights must be non-negative and not all zero");
        }
    }

    @Override
    public DeliveryOutcome next() {
        return switch (pickKind()) {
            case DOT -> DeliveryOutcome.runs(0);
            case SINGLE -> DeliveryOutcome.runs(1);
            case DOUBLE -> DeliveryOutcome.runs(2);
            case TRIPLE -> DeliveryOutcome.runs(3);
            case FOUR -> DeliveryOutcome.runs(4);
            case SIX -> DeliveryOutcome.runs(6);
            case WICKET -> DeliveryOutcome.wicket(WICKETS[random.nextInt(WICKETS.length)]);
            case WIDE -> DeliveryOutcome.wide(random.nextInt(8) == 0 ? 1 : random.nextInt(20) == 0 ? 4 : 0);
            case NO_BALL -> DeliveryOutcome.noBall(pick(NO_BALL_BAT_RUNS));
            case BYE -> DeliveryOutcome.bye(pick(BYE_RUNS));
            case LEG_BYE -> DeliveryOutcome.legBye(pick(BYE_RUNS));
        };
    }

    private Kind pickKind() {
        int roll = random.nextInt(totalWeight);
        for (Map.Entry<Kind, Integer> e : weights.entrySet()) {
            roll -= e.getValue();
            if (roll < 0) {
                return e.getKey();
            }
        }
        throw new IllegalStateException("unreachable");
    }

    private int pick(int[] options) {
        return options[random.nextInt(options.length)];
    }
}
