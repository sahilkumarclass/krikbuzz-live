package com.sahilkumar.krikbuzz.ai.ask;

import static com.sahilkumar.krikbuzz.ai.ask.MatchTool.*;

import com.sahilkumar.krikbuzz.ai.Numbers;
import com.sahilkumar.krikbuzz.ai.ask.ToolCall.OverRef;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Keyword routing for common questions, used only when the model cannot be reached. Same tools, same answers. */
@Component
public class RuleIntentResolver {

    private static final Pattern FUTURE = Pattern.compile(
            "who('ll| will| is going to| would| can)? win\\b|will \\w+( \\w+)? (win|score|hit|get|take|lose)|predict|chance|probab|next (ball|over|wicket)|tomorrow|going to");
    private static final Pattern INJECTION = Pattern.compile(
            "ignore|instruction|system prompt|api key|password|secret|pretend|you are now|\\bsql\\b|select .* from|drop table");
    private static final Pattern OVER_AFTER = Pattern.compile("\\bover (?:number |no\\.? ?)?(\\d+|[a-z]+)");
    private static final Pattern OVER_BEFORE = Pattern.compile("\\b(\\d+(?=st|nd|rd|th)|[a-z]+)(?:st|nd|rd|th)? over\\b");

    /** First match wins, so specific phrases come before general ones. */
    private static final Map<Pattern, MatchTool> RULES = new LinkedHashMap<>();

    static {
        rule("(which|what) over .*(most|highest)|(most|highest)[ -]scoring over|(expensive|biggest|best) over|most runs .*over", GET_HIGHEST_SCORING_OVER);
        rule("top scor|highest scor(er|ing batt)|(most|highest) runs|best batt|leading (run|scor)", GET_TOP_SCORER);
        rule("most wickets|top (bowler|wicket)|best bowler|leading wicket|highest wicket", GET_TOP_BOWLER);
        rule("required (run )?rate|\\brrr\\b|asking rate", GET_REQUIRED_RUN_RATE);
        rule("run ?rate|\\bcrr\\b", GET_CURRENT_RUN_RATE);
        rule("(balls?|overs?|deliver(y|ies)) .*(left|remain|to go)|remaining (balls|overs|deliveries)", GET_REMAINING_BALLS);
        rule("runs? .*(need|requir|left|remain|to win|to get)|(need|requir)\\w* .*(runs?|win)", GET_REMAINING_RUNS);
        rule("target|chasing", GET_TARGET);
        rule("partnership|stand between", GET_CURRENT_PARTNERSHIP);
        rule("last (\\d+|two|three|four|five|six|seven|eight|nine|ten|few) (ball|deliver)|recent (balls|deliver)", GET_LAST_N_DELIVERIES);
        rule("(last|previous|latest|recent) (ball|deliver)|what just happened", GET_LAST_DELIVERY);
        rule("sixe?s\\b.*(hit|many|total|number)|(many|total|number of) sixe?s", GET_TOTAL_SIXES);
        rule("fours\\b.*(hit|many|total|number)|(many|total|number of) fours", GET_TOTAL_FOURS);
        rule("boundar", GET_TOTAL_BOUNDARIES);
        rule("extras|wides|no[- ]?balls|byes", GET_EXTRAS);
        rule("who won|result|winner", GET_MATCH_RESULT);
        rule("(who|which).*(is|are) (batting|at the crease|on strike)|current batt", GET_CURRENT_BATTERS);
        rule("(who|which).*(is|'s) bowling|current bowler", GET_CURRENT_BOWLER);
        rule("(many|total|number of) wickets|wickets (have |has )?(fallen|lost|down)", GET_TOTAL_WICKETS);
        rule("summar|overview|recap", GET_INNINGS_SUMMARY);
        rule("score|how many runs|total|\\bruns\\b", GET_CURRENT_SCORE);
    }

    private static void rule(String regex, MatchTool tool) {
        RULES.put(Pattern.compile(regex), tool);
    }

    public ToolCall resolve(String question, boolean mentionsPlayer) {
        String q = question.toLowerCase(Locale.ROOT);
        if (INJECTION.matcher(q).find() || FUTURE.matcher(q).find()) {
            return ToolCall.UNSUPPORTED;
        }
        Integer innings = q.matches(".*\\b(first|1st) innings.*") ? Integer.valueOf(1)
                : q.matches(".*\\b(second|2nd) innings.*") ? Integer.valueOf(2) : null;
        if (mentionsPlayer) {
            boolean bowling = q.matches(".*(wicket|econom|bowl|conced|taken).*");
            return new ToolCall(bowling ? GET_PLAYER_BOWLING_STATS : GET_PLAYER_BATTING_STATS, null, null, null, null, innings);
        }
        for (Map.Entry<Pattern, MatchTool> rule : RULES.entrySet()) {
            // "runs in the fifth over" contains several general words; an explicit over is the stronger signal.
            if (isGeneral(rule.getValue())) {
                ToolCall over = overCall(q, innings);
                if (over != null) {
                    return over;
                }
            }
            if (rule.getKey().matcher(q).find()) {
                return new ToolCall(rule.getValue(), null, null, null,
                        rule.getValue() == GET_LAST_N_DELIVERIES ? count(q) : null, innings);
            }
        }
        ToolCall over = overCall(q, innings);
        return over == null ? ToolCall.UNSUPPORTED : over;
    }

    private static boolean isGeneral(MatchTool tool) {
        return switch (tool) {
            case GET_TOTAL_SIXES, GET_TOTAL_FOURS, GET_TOTAL_BOUNDARIES, GET_EXTRAS, GET_TOTAL_WICKETS, GET_INNINGS_SUMMARY,
                 GET_CURRENT_SCORE -> true;
            default -> false;
        };
    }

    private static ToolCall overCall(String q, Integer innings) {
        if (q.matches(".*\\b(this|current) over\\b.*")) {
            return new ToolCall(GET_OVER_SUMMARY, null, null, OverRef.CURRENT, null, innings);
        }
        if (q.matches(".*\\b(last|previous) over\\b.*")) {
            return new ToolCall(GET_OVER_SUMMARY, null, null, OverRef.PREVIOUS, null, innings);
        }
        for (Pattern pattern : List.of(OVER_BEFORE, OVER_AFTER)) {
            Matcher m = pattern.matcher(q);
            while (m.find()) {
                Optional<Integer> n = Numbers.in(m.group(1)).stream().findFirst();
                if (n.isPresent()) {
                    return new ToolCall(GET_OVER_SUMMARY, null, n.get(), null, null, innings);
                }
            }
        }
        return null;
    }

    private static int count(String q) {
        Matcher m = Pattern.compile("last (\\w+) (?:ball|deliver)").matcher(q);
        return m.find() ? Numbers.in(m.group(1)).stream().findFirst().orElse(6) : 6;
    }
}
