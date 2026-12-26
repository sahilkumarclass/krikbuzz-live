package com.sahilkumar.krikbuzz.cricket;

import java.util.Optional;

public final class MatchResultCalculator {

    private MatchResultCalculator() {
    }

    /** @param winner empty for a tie */
    public record Result(Optional<Side> winner, int margin, boolean byWickets) {
        public String describe(String battedFirst, String battedSecond) {
            if (winner.isEmpty()) {
                return "Match tied";
            }
            String team = winner.get() == Side.BATTED_FIRST ? battedFirst : battedSecond;
            String unit = byWickets ? "wicket" : "run";
            return team + " won by " + margin + " " + unit + (margin == 1 ? "" : "s");
        }
    }

    public enum Side { BATTED_FIRST, BATTED_SECOND }

    public static Result calculate(int firstRuns, int secondRuns, int secondWickets) {
        if (secondRuns > firstRuns) {
            return new Result(Optional.of(Side.BATTED_SECOND), 10 - secondWickets, true);
        }
        if (secondRuns < firstRuns) {
            return new Result(Optional.of(Side.BATTED_FIRST), firstRuns - secondRuns, false);
        }
        return new Result(Optional.empty(), 0, false);
    }
}
