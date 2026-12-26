package com.sahilkumar.krikbuzz.match.dto;

import com.sahilkumar.krikbuzz.player.PlayerRef;
import com.sahilkumar.krikbuzz.team.TeamRef;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record InningsCard(
        int number, String status, TeamRef battingTeam, TeamRef bowlingTeam, int runs, int wickets, int legalBalls,
        String overs, double runRate, int extras, Integer target,
        PlayerRef striker, PlayerRef nonStriker, PlayerRef bowler,
        List<Batter> batting, List<Bowler> bowling, List<PlayerRef> yetToBat) {

    public record Batter(PlayerRef player, int runs, int balls, int fours, int sixes, double strikeRate,
                         boolean isOut, String dismissal, PlayerRef dismissedBy) {
    }

    public record Bowler(PlayerRef player, int legalBalls, String overs, int runs, int wickets, int wides, int noBalls,
                         double economy) {
    }
}
