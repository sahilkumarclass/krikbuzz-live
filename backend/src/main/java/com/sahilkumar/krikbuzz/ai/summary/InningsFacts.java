package com.sahilkumar.krikbuzz.ai.summary;

import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.InningsCard.Batter;
import com.sahilkumar.krikbuzz.match.dto.InningsCard.Bowler;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics.OverRuns;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** True statements about a finished innings, computed here. The model chooses among them; it never writes one. */
public record InningsFacts(String headline, List<String> candidates) {

    public static InningsFacts from(InningsCard i, List<OverRuns> overs) {
        String team = i.battingTeam().name();
        String headline = team + " finished on " + i.runs() + "/" + i.wickets() + " after " + i.overs() + " overs.";
        List<String> facts = new ArrayList<>();
        i.batting().stream().filter(b -> b.runs() > 0).sorted(Comparator.comparingInt(Batter::runs).reversed()).limit(2)
                .forEach(b -> facts.add(b.player().name() + " scored " + n(b.runs(), "run") + " from " + n(b.balls(), "ball") + "."));
        i.bowling().stream().filter(b -> b.wickets() > 0).sorted(Comparator.comparingInt(Bowler::wickets).reversed()
                .thenComparingInt(Bowler::runs)).limit(1)
                .forEach(b -> facts.add(b.player().name() + " took " + n(b.wickets(), "wicket") + " for " + n(b.runs(), "run") + "."));
        overs.stream().max(Comparator.comparingInt(OverRuns::runs))
                .ifPresent(o -> facts.add("Over " + o.over() + " was the most expensive, with " + n(o.runs(), "run") + "."));
        int fours = i.batting().stream().mapToInt(Batter::fours).sum();
        int sixes = i.batting().stream().mapToInt(Batter::sixes).sum();
        facts.add(team + " hit " + n(fours, "four") + " and " + sixes + (sixes == 1 ? " six." : " sixes."));
        facts.add(team + " received " + n(i.extras(), "extra") + ".");
        if (overs.size() >= 6) {
            facts.add(team + " scored " + n(overs.stream().filter(o -> o.over() <= 6).mapToInt(OverRuns::runs).sum(), "run")
                    + " in the first 6 overs.");
        }
        if (overs.size() == 20) {
            facts.add(team + " scored " + n(overs.stream().filter(o -> o.over() > 15).mapToInt(OverRuns::runs).sum(), "run")
                    + " in the final 5 overs.");
        }
        return new InningsFacts(headline, List.copyOf(facts));
    }

    private static String n(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s");
    }
}
