package com.sahilkumar.krikbuzz.ai.ask;

import com.sahilkumar.krikbuzz.ai.Numbers;
import com.sahilkumar.krikbuzz.ai.ask.ToolCall.OverRef;
import com.sahilkumar.krikbuzz.ball.repository.BallHistoryDao;
import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import com.sahilkumar.krikbuzz.ball.service.TemplateCommentary;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.InningsCard.Batter;
import com.sahilkumar.krikbuzz.match.dto.InningsCard.Bowler;
import com.sahilkumar.krikbuzz.match.dto.MatchSnapshot;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics.OverRuns;
import com.sahilkumar.krikbuzz.match.dto.MatchSummary;
import com.sahilkumar.krikbuzz.match.service.MatchQueryService;
import com.sahilkumar.krikbuzz.player.Player;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import com.sahilkumar.krikbuzz.team.TeamRef;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs an approved tool and words the answer. Every number in an answer is read or computed here from stored rows, in one
 * database snapshot; no model output reaches the text.
 */
@Service
@RequiredArgsConstructor
public class MatchFactsService {

    public static final String REFUSAL = "I can only answer questions supported by the recorded match data.";
    private static final String NOT_YET = "That information is not available yet.";
    private static final int MAX_DELIVERIES = 12;

    private final MatchQueryService matches;
    private final BallHistoryDao history;
    private final TemplateCommentary template;
    private final SquadDirectory squads;
    private final JdbcClient jdbc;

    /** @param asOfSeq the ball the answer is correct as of */
    public record Answer(String text, long asOfSeq) {
    }

    /** Everything one tool run needs, read in a single snapshot. */
    private record Context(MatchSnapshot snap, String question, ToolCall call, List<InningsCard> scope) {
        MatchSummary match() {
            return snap.summary();
        }

        InningsCard current() {
            return snap.innings().getLast();
        }

        /** The innings the question names, else the current one. */
        InningsCard focus() {
            return scope.size() == 1 ? scope.getFirst() : current();
        }
    }

    public boolean mentionsPlayer(String matchId, String question) {
        return !PlayerMatcher.find(question, playersOf(matches.require(matchId).getTeamAId(),
                matches.require(matchId).getTeamBId())).isEmpty();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Answer answer(String matchId, String question, ToolCall call) {
        MatchSnapshot snap = matches.snapshot(matchId);
        long seq = snap.summary().latestSeq();
        if (call.tool() == MatchTool.UNSUPPORTED) {
            return new Answer(REFUSAL, seq);
        }
        if (snap.innings().isEmpty() || seq == 0) {
            return new Answer(NOT_YET, seq);
        }
        List<InningsCard> scope = scope(snap, question, call);
        String text = scope.isEmpty() ? "That innings has not started yet."
                : run(new Context(snap, question, call, scope));
        return new Answer(text, seq);
    }

    private String run(Context c) {
        return switch (c.call().tool()) {
            case GET_CURRENT_SCORE -> score(c.focus());
            case GET_CURRENT_RUN_RATE -> c.focus().legalBalls() == 0 ? NOT_YET
                    : c.focus().battingTeam().name() + "'s run rate is " + rate(c.focus().runRate()) + " after "
                    + c.focus().overs() + " overs.";
            case GET_REQUIRED_RUN_RATE -> requiredRate(c);
            case GET_TOP_SCORER -> topScorer(c);
            case GET_TOP_BOWLER -> topBowler(c);
            case GET_PLAYER_BATTING_STATS -> player(c, false);
            case GET_PLAYER_BOWLING_STATS -> player(c, true);
            case GET_TOTAL_WICKETS -> perInnings(c, i -> i.battingTeam().name() + " have lost "
                    + count(i.wickets(), "wicket") + ".");
            case GET_TOTAL_SIXES -> tally(c, "six", "sixes", Batter::sixes);
            case GET_TOTAL_FOURS -> tally(c, "four", "fours", Batter::fours);
            case GET_TOTAL_BOUNDARIES -> tally(c, "boundary", "boundaries", b -> b.fours() + b.sixes());
            case GET_LAST_DELIVERY -> deliveries(c, 1);
            case GET_LAST_N_DELIVERIES -> c.call().count() == null ? deliveries(c, 6)
                    : stated(c, c.call().count()) && c.call().count() > 0
                    ? deliveries(c, Math.min(c.call().count(), MAX_DELIVERIES)) : REFUSAL;
            case GET_OVER_SUMMARY -> overSummary(c);
            case GET_HIGHEST_SCORING_OVER -> highestOver(c);
            case GET_CURRENT_PARTNERSHIP -> partnership(c);
            case GET_CURRENT_BATTERS -> batters(c);
            case GET_CURRENT_BOWLER -> c.current().bowler() == null || finished(c.current()) ? NOT_YET
                    : c.current().bowler().name() + " is bowling for " + c.current().bowlingTeam().name() + ".";
            case GET_TARGET -> c.match().target() == null
                    ? "There is no target yet: the first innings is still in progress."
                    : c.current().battingTeam().name() + " need " + c.match().target() + " to win.";
            case GET_REMAINING_RUNS -> remainingRuns(c);
            case GET_REMAINING_BALLS -> finished(c.current()) ? "The innings is over; no balls remain."
                    : count(c.match().ballsRemaining(), "ball") + " remain" + (c.match().ballsRemaining() == 1 ? "s" : "")
                    + " in " + c.current().battingTeam().name() + "'s innings.";
            case GET_EXTRAS -> perInnings(c, i -> count(i.extras(), "extra") + " in " + i.battingTeam().name() + "'s innings.");
            case GET_INNINGS_SUMMARY -> summary(c);
            case GET_MATCH_RESULT -> c.match().result() != null ? c.match().result() + "."
                    : "The match is still in progress. " + score(c.current());
            case UNSUPPORTED -> REFUSAL;
        };
    }

    // ---- scope and argument checks ----------------------------------------------------------------------------------

    /** Innings come from words in the question itself, never from the model alone. */
    private static List<InningsCard> scope(MatchSnapshot snap, String question, ToolCall call) {
        String q = " " + question.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        if (call.innings() != null && q.contains("inning")) {
            return snap.innings().stream().filter(i -> i.number() == call.innings()).toList();
        }
        List<TeamRef> named = Stream.of(snap.summary().teamA(), snap.summary().teamB())
                .filter(t -> q.contains(" " + t.name().toLowerCase(Locale.ROOT) + " ")
                        || q.contains(" " + t.shortName().toLowerCase(Locale.ROOT) + " ")).toList();
        if (named.size() == 1) {
            boolean bowlingQuestion = call.tool() == MatchTool.GET_TOP_BOWLER;
            return snap.innings().stream().filter(i ->
                    (bowlingQuestion ? i.bowlingTeam() : i.battingTeam()).equals(named.getFirst())).toList();
        }
        return snap.innings();
    }

    /** A number the model extracted counts only if the fan actually wrote it. */
    private static boolean stated(Context c, int n) {
        return Numbers.in(c.question()).contains(n);
    }

    private Collection<Player> playersOf(String teamA, String teamB) {
        return Stream.concat(squads.squad(teamA).stream(), squads.squad(teamB).stream()).toList();
    }

    // ---- answers ---------------------------------------------------------------------------------------------------

    private static String score(InningsCard i) {
        return i.battingTeam().name() + (finished(i) ? " finished on " : " are ") + i.runs() + "/" + i.wickets()
                + " after " + i.overs() + " overs.";
    }

    private static String requiredRate(Context c) {
        if (c.match().target() == null) {
            return "There is no required run rate in the first innings.";
        }
        return c.match().requiredRunRate() == null ? "The chase is over." : c.current().battingTeam().name() + " need "
                + rate(c.match().requiredRunRate()) + " runs an over: " + c.match().runsRequired() + " from "
                + count(c.match().ballsRemaining(), "ball") + ".";
    }

    private static String remainingRuns(Context c) {
        if (c.match().target() == null) {
            return "There is no target yet: the first innings is still in progress.";
        }
        return finished(c.current()) ? c.match().result() + "." : c.current().battingTeam().name() + " need "
                + count(c.match().runsRequired(), "run") + " from " + count(c.match().ballsRemaining(), "ball") + ".";
    }

    private static String topScorer(Context c) {
        List<Batter> all = c.scope().stream().flatMap(i -> i.batting().stream()).toList();
        int best = all.stream().mapToInt(Batter::runs).max().orElse(0);
        if (best == 0) {
            return "No batter has scored yet.";
        }
        List<String> leaders = all.stream().filter(b -> b.runs() == best)
                .map(b -> b.player().name() + " (" + count(b.balls(), "ball") + ")").toList();
        return leaders.size() == 1 ? leaders.getFirst().replaceFirst(" \\(", " is the top scorer with " + best + " runs from ")
                .replaceFirst("\\)$", ".")
                : join(leaders) + " are level as top scorers with " + count(best, "run") + " each.";
    }

    private static String topBowler(Context c) {
        List<Bowler> all = c.scope().stream().flatMap(i -> i.bowling().stream()).toList();
        int best = all.stream().mapToInt(Bowler::wickets).max().orElse(0);
        if (best == 0) {
            return "No bowler has taken a wicket yet.";
        }
        List<String> leaders = all.stream().filter(b -> b.wickets() == best).map(b -> b.player().name()).toList();
        return leaders.size() == 1 ? leaders.getFirst() + " has the most wickets with " + best + "."
                : join(leaders) + " have the most wickets with " + best + " each.";
    }

    private String player(Context c, boolean bowling) {
        Collection<Player> players = playersOf(c.match().teamA().id(), c.match().teamB().id());
        List<Player> found = PlayerMatcher.find(c.question(), players);
        if (found.isEmpty()) {
            found = PlayerMatcher.find(c.call().player(), players);
        }
        if (found.isEmpty()) {
            return "I could not find that player in this match.";
        }
        if (found.size() > 1) {
            return "Which player do you mean: " + found.stream().map(Player::getName).collect(Collectors.joining(" or ")) + "?";
        }
        String id = found.getFirst().getId();
        String name = found.getFirst().getName();
        if (bowling) {
            return c.snap().innings().stream().flatMap(i -> i.bowling().stream()).filter(b -> b.player().id().equals(id))
                    .findFirst().map(b -> name + " has " + count(b.wickets(), "wicket") + " for " + count(b.runs(), "run")
                            + " in " + b.overs() + " overs, an economy of " + rate(b.economy()) + ".")
                    .orElse(name + " has not bowled in this match.");
        }
        return c.snap().innings().stream().flatMap(i -> i.batting().stream()).filter(b -> b.player().id().equals(id))
                .findFirst().map(b -> name + (b.isOut() ? " was out for " : " is on ") + count(b.runs(), "run") + " from "
                        + count(b.balls(), "ball") + ", with " + count(b.fours(), "four") + " and "
                        + b.sixes() + (b.sixes() == 1 ? " six" : " sixes") + ", a strike rate of " + rate(b.strikeRate()) + ".")
                .orElse(name + " has not batted in this match.");
    }

    private static String tally(Context c, String one, String many, ToIntFunction<Batter> value) {
        List<String> parts = c.scope().stream().map(i -> i.battingTeam().name() + " " + sum(i, value)).toList();
        int total = c.scope().stream().mapToInt(i -> sum(i, value)).sum();
        String noun = total == 1 ? one : many;
        return parts.size() == 1
                ? c.scope().getFirst().battingTeam().name() + " have hit " + total + " " + noun + "."
                : total + " " + noun + " in the match: " + String.join(", ", parts) + ".";
    }

    private static int sum(InningsCard i, ToIntFunction<Batter> value) {
        return i.batting().stream().mapToInt(value).sum();
    }

    private String deliveries(Context c, int n) {
        List<BallRow> rows = history.latest(c.match().cycleId(), c.match().id(), n);
        if (rows.isEmpty()) {
            return NOT_YET;
        }
        if (n == 1) {
            return "Last ball (" + label(rows.getFirst()) + "): " + template.describe(rows.getFirst());
        }
        int runs = rows.stream().mapToInt(BallRow::totalRuns).sum();
        long wickets = rows.stream().filter(BallRow::wicket).count();
        return "Last " + count(rows.size(), "ball") + ": " + count(runs, "run") + ", " + count((int) wickets, "wicket") + ". "
                + rows.reversed().stream().map(b -> label(b) + " " + symbol(b)).collect(Collectors.joining(", ")) + ".";
    }

    private static String label(BallRow b) {
        return (b.overNumber() - 1) + "." + ((b.legalBallsAfter() - (b.legal() ? 1 : 0)) % 6 + 1);
    }

    private static String symbol(BallRow b) {
        if (b.wicket()) {
            return "wicket";
        }
        String extra = b.extraType() == null ? "" : " " + b.extraType().toLowerCase(Locale.ROOT).replace('_', ' ');
        return b.totalRuns() == 0 ? "dot" : b.totalRuns() + extra;
    }

    private MatchStatistics.InningsStatistics statistics(Context c, InningsCard i) {
        return matches.statistics(c.match().id()).innings().stream().filter(s -> s.innings() == i.number()).findFirst().orElseThrow();
    }

    private String overSummary(Context c) {
        List<OverRuns> overs = statistics(c, c.focus()).overs();
        Integer wanted = c.call().over();
        if (c.call().overRef() == OverRef.CURRENT) {
            wanted = overs.stream().filter(o -> !o.complete()).map(OverRuns::over).findFirst()
                    .orElse(overs.isEmpty() ? null : overs.getLast().over());
        } else if (c.call().overRef() == OverRef.PREVIOUS) {
            wanted = overs.stream().filter(OverRuns::complete).map(OverRuns::over).reduce((a, b) -> b).orElse(null);
        } else if (wanted == null || !stated(c, wanted)) {
            return REFUSAL;
        }
        Integer over = wanted;
        String team = c.focus().battingTeam().name();
        if (over != null && (over < 1 || over > c.match().maxOvers())) {
            return "This is a " + c.match().maxOvers() + "-over match.";
        }
        return overs.stream().filter(o -> Integer.valueOf(o.over()).equals(over)).findFirst()
                .map(o -> team + (o.complete() || finished(c.focus()) ? " scored " : " have scored ") + count(o.runs(), "run")
                        + " and lost " + count(o.wickets(), "wicket") + " in over " + o.over()
                        + (o.complete() ? "." : finished(c.focus()) ? ", which was not completed." : " so far."))
                .orElse(over == null ? NOT_YET : "Over " + over + " of " + team + "'s innings has not been bowled.");
    }

    private String highestOver(Context c) {
        record Entry(String team, OverRuns over) {
        }
        List<Entry> all = new ArrayList<>();
        for (InningsCard i : c.scope()) {
            statistics(c, i).overs().forEach(o -> all.add(new Entry(i.battingTeam().name(), o)));
        }
        int best = all.stream().mapToInt(e -> e.over().runs()).max().orElse(-1);
        if (best < 0) {
            return NOT_YET;
        }
        List<String> top = all.stream().filter(e -> e.over().runs() == best)
                .map(e -> "over " + e.over().over() + " of " + e.team() + "'s innings").toList();
        String text = join(top) + (top.size() == 1 ? " produced the most runs: " : " share the most runs: ") + best
                + (top.size() == 1 ? "." : " each.");
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private String partnership(Context c) {
        InningsCard i = c.current();
        if (finished(i) || i.striker() == null) {
            return "There is no partnership in progress.";
        }
        return jdbc.sql("""
                with cur as (select id from innings where cycle_id = :cycle and innings_number = :innings),
                last as (select coalesce(max(seq), 0) as seq from balls where innings_id = (select id from cur) and is_wicket)
                select coalesce(sum(total_runs), 0)::int as runs,
                       (count(*) filter (where extra_type is distinct from 'WIDE'))::int as balls
                from balls where innings_id = (select id from cur) and seq > (select seq from last)""")
                .param("cycle", c.match().cycleId()).param("innings", i.number())
                .query((r, n) -> i.striker().name() + " and " + i.nonStriker().name() + " have added "
                        + count(r.getInt("runs"), "run") + " from " + count(r.getInt("balls"), "ball") + ".").single();
    }

    private static String batters(Context c) {
        InningsCard i = c.current();
        if (finished(i) || i.striker() == null) {
            return "Nobody is batting right now.";
        }
        return Stream.of(i.striker(), i.nonStriker()).map(p -> i.batting().stream().filter(b -> b.player().equals(p)).findFirst()
                .map(b -> p.name() + " (" + b.runs() + " from " + b.balls() + ")").orElse(p.name()))
                .collect(Collectors.joining(" and ")) + " are batting for " + i.battingTeam().name() + ".";
    }

    private static String summary(Context c) {
        InningsCard i = c.focus();
        Context only = new Context(c.snap(), c.question(), c.call(), List.of(i));
        return score(i) + " " + topScorer(only) + " " + topBowler(only);
    }

    // ---- wording helpers -------------------------------------------------------------------------------------------

    private static String perInnings(Context c, java.util.function.Function<InningsCard, String> line) {
        return c.scope().stream().map(line).collect(Collectors.joining(" "));
    }

    private static boolean finished(InningsCard i) {
        return i.status().equals("COMPLETED");
    }

    private static String count(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    private static String rate(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String join(List<String> items) {
        return items.size() == 1 ? items.getFirst()
                : String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.getLast();
    }
}
