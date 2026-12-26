package com.sahilkumar.krikbuzz.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.ai.commentary.CommentaryFacts;
import com.sahilkumar.krikbuzz.ai.commentary.CommentaryValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CommentaryValidatorTest {

    private static final CommentaryFacts FOUR = ball(4, 0, null, null);
    private static final CommentaryFacts DOT = ball(0, 0, null, null);
    private static final CommentaryFacts WICKET = ball(0, 0, null, "BOWLED");
    private static final CommentaryFacts WIDE = ball(0, 1, "WIDE", null);

    private static CommentaryFacts ball(int bat, int extra, String extraType, String wicket) {
        return new CommentaryFacts(1, "Virat Kohli", "Pat Cummins", bat, extra, extraType, !"WIDE".equals(extraType),
                wicket != null, wicket);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FOUR! Kohli collects four runs off Cummins.", "Four more to Kohli, and Cummins can only watch.",
            "Kohli finds the boundary against Cummins!"})
    void acceptsGroundedLines(String line) {
        assertThat(CommentaryValidator.problem(line, FOUR)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Kohli smashes a 145 km/h yorker through extra cover.", "Kohli drives Cummins for four.", "SIX! Kohli launches Cummins.",
            "Kohli brings up his fifty with a four off Cummins!", "The crowd roars as Kohli hits four.", "Four runs.",
            "OUT! Kohli departs to Cummins.", "Kohli hits four off Cummins, moving to 67.", "Kohli hits four\noff Cummins",
            "<b>Kohli</b> hits four off Cummins", ""})
    void rejectsInventedOrContradictoryLines(String line) {
        assertThat(CommentaryValidator.problem(line, FOUR)).isPresent();
    }

    @Test
    void wicketsAndExtrasMustBeDescribedAsSuch() {
        assertThat(CommentaryValidator.problem("OUT! Kohli is bowled by Cummins.", WICKET)).isEmpty();
        assertThat(CommentaryValidator.problem("No run from Kohli off Cummins.", WICKET)).isPresent();
        assertThat(CommentaryValidator.problem("A wide from Cummins adds one.", WIDE)).isEmpty();
        assertThat(CommentaryValidator.problem("Kohli leaves it from Cummins.", WIDE)).isPresent();
        assertThat(CommentaryValidator.problem("A wide from Cummins.", DOT)).isPresent();
        assertThat(CommentaryValidator.problem("Kohli takes a single off Cummins.", DOT)).isPresent();
        assertThat(CommentaryValidator.problem("Kohli finds the boundary off Cummins.", DOT)).isPresent();
        assertThat(CommentaryValidator.problem("Cummins keeps Kohli quiet.", DOT)).isEmpty();
    }
}
