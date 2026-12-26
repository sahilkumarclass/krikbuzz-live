package com.sahilkumar.krikbuzz.match.dto;

import java.util.List;

public record MatchStatistics(long cycleId, long latestSeq, List<InningsStatistics> innings) {

    public record InningsStatistics(int innings, String battingTeamId, int fours, int sixes, int dots, int extras,
                                    List<OverRuns> overs) {
    }

    /** @param complete false for the over in progress or one cut short by the end of the innings */
    public record OverRuns(int over, int runs, int wickets, boolean complete) {
    }
}
