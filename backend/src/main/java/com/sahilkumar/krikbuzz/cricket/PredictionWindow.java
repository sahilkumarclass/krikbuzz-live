package com.sahilkumar.krikbuzz.cricket;

import java.util.Optional;

/**
 * Which over fans may predict next. The over is one-based: over 1 is displayed as 0.1-0.6.
 * During the last over of the first innings the window moves to over 1 of the chase.
 */
public record PredictionWindow(int innings, int over) {

    public static Optional<PredictionWindow> next(int innings, int legalBalls, int overDeliveries,
                                                  int maxOvers, boolean inningsCompleted) {
        int candidate = OverManager.currentOver(legalBalls) + (overDeliveries > 0 ? 1 : 0);
        if (!inningsCompleted && candidate <= maxOvers) {
            return Optional.of(new PredictionWindow(innings, candidate));
        }
        return innings == 1 ? Optional.of(new PredictionWindow(2, 1)) : Optional.empty();
    }
}
