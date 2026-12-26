package com.sahilkumar.krikbuzz.prediction.service;

import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.InvalidPredictionOverException;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.PredictionLockedException;
import java.util.Optional;

/** Decides whether an over may still be predicted. Pure, so the locking boundary is easy to test. */
public final class PredictionRules {

    private PredictionRules() {
    }

    public static void check(int innings, int over, int maxOvers, int lookahead, Optional<PredictionWindow> window) {
        if (innings != 1 && innings != 2) {
            throw new InvalidPredictionOverException("Innings must be 1 or 2.");
        }
        if (over < 1 || over > maxOvers) {
            throw new InvalidPredictionOverException("Over must be between 1 and " + maxOvers + ".");
        }
        PredictionWindow open = window.orElseThrow(
                () -> new PredictionLockedException("Predictions reopen when the next match starts."));
        int requested = (innings - 1) * maxOvers + over;
        int first = (open.innings() - 1) * maxOvers + open.over();
        if (requested < first) {
            throw new PredictionLockedException("This over has already started.");
        }
        if (innings != open.innings() || requested >= first + lookahead) {
            throw new InvalidPredictionOverException(
                    "Only innings " + open.innings() + ", over " + open.over() + " can be predicted right now.");
        }
    }
}
