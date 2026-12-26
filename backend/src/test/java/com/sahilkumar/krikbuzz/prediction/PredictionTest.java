package com.sahilkumar.krikbuzz.prediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.InvalidPredictionOverException;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.PredictionLockedException;
import com.sahilkumar.krikbuzz.prediction.service.PredictionRules;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PredictionTest {

    @ParameterizedTest
    @CsvSource({"0,0-5", "5,0-5", "6,6-10", "10,6-10", "11,11+", "36,11+"})
    void bucketEdges(int runs, String label) {
        assertThat(Bucket.ofRuns(runs).label).isEqualTo(label);
    }

    @ParameterizedTest
    @CsvSource({"0-5,3,10", "0-5,8,3", "0-5,14,0", "6-10,3,3", "6-10,8,10", "6-10,14,3", "11+,3,0", "11+,8,3", "11+,14,10"})
    void scoringMatrix(String predicted, int runs, int points) {
        assertThat(Bucket.parse(predicted).orElseThrow().pointsFor(Bucket.ofRuns(runs))).isEqualTo(points);
    }

    @Test
    void windowMovesWithTheMatch() {
        assertThat(PredictionWindow.next(1, 0, 0, 20, false)).contains(new PredictionWindow(1, 1));
        assertThat(PredictionWindow.next(1, 0, 1, 20, false)).contains(new PredictionWindow(1, 2));
        assertThat(PredictionWindow.next(1, 30, 0, 20, false)).contains(new PredictionWindow(1, 6));
        assertThat(PredictionWindow.next(1, 114, 1, 20, false)).contains(new PredictionWindow(2, 1));
        assertThat(PredictionWindow.next(1, 50, 2, 20, true)).contains(new PredictionWindow(2, 1));
        assertThat(PredictionWindow.next(2, 114, 1, 20, false)).isEmpty();
    }

    @Test
    void onlyTheOpenOverIsAccepted() {
        Optional<PredictionWindow> open = Optional.of(new PredictionWindow(1, 6));
        assertThatCode(() -> PredictionRules.check(1, 6, 20, 1, open)).doesNotThrowAnyException();
        assertThatThrownBy(() -> PredictionRules.check(1, 5, 20, 1, open)).isInstanceOf(PredictionLockedException.class);
        assertThatThrownBy(() -> PredictionRules.check(1, 7, 20, 1, open)).isInstanceOf(InvalidPredictionOverException.class);
        assertThatThrownBy(() -> PredictionRules.check(2, 1, 20, 1, open)).isInstanceOf(InvalidPredictionOverException.class);
        assertThatThrownBy(() -> PredictionRules.check(0, 6, 20, 1, open)).isInstanceOf(InvalidPredictionOverException.class);
        assertThatThrownBy(() -> PredictionRules.check(1, 21, 20, 1, open)).isInstanceOf(InvalidPredictionOverException.class);
        assertThatThrownBy(() -> PredictionRules.check(2, 20, 20, 1, Optional.empty())).isInstanceOf(PredictionLockedException.class);
    }
}
