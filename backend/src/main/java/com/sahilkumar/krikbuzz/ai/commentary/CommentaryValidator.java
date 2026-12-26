package com.sahilkumar.krikbuzz.ai.commentary;

import com.sahilkumar.krikbuzz.ai.Numbers;
import com.sahilkumar.krikbuzz.ball.service.TemplateCommentary;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Rejects a line that contradicts its ball or adds detail the simulator never produced. */
public final class CommentaryValidator {

    private static final int MAX_LENGTH = 180;

    /** Things the simulator does not know: shot, direction, field, pace, technique, crowd, weather, milestones. */
    private static final Pattern INVENTED = Pattern.compile("\\b(" + String.join("|",
            "km/?h", "kph", "mph", "pace", "yorkers?", "bouncers?", "full[- ]toss", "googl(y|ies)", "doosra", "slower ball",
            "in-?swing\\w*", "out-?swing\\w*", "swinging", "seam\\w*", "spin\\w*", "short ball", "length ball", "half[- ]volley",
            "covers?", "extra cover", "mid-?(on|off|wicket)", "long-?(on|off)", "point", "square leg", "fine leg", "third man",
            "slips?", "gully", "sweeper", "on side", "off side", "leg side", "straight down",
            "pull(s|ed)?", "hook(s|ed)?", "sweeps?", "swept", "cut(s)?", "driv(e|es|en)", "drove", "flick(s|ed)?", "lofted",
            "glanc\\w*", "slog\\w*", "scoop\\w*", "edge[sd]?", "top[- ]edge",
            "crowd", "fans?", "stadium", "roar\\w*", "cheer\\w*", "applau\\w*",
            "century", "hundred", "fifty", "half[- ]century", "milestone", "record", "hat-?trick", "maiden", "partnership",
            "keeper", "fielders?", "dive[sd]?", "diving", "stumps? (cartwheel|fly)\\w*", "metres?", "meters?", "yards?") + ")\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WICKET_WORDS = Pattern.compile(
            "\\b(out|wicket|bowled|caught|lbw|stumped|run out|dismiss\\w*|departs?|gone|falls?)\\b", Pattern.CASE_INSENSITIVE);

    private CommentaryValidator() {
    }

    /** @return why the line is unusable, or empty if it is fine */
    public static Optional<String> problem(String line, CommentaryFacts f) {
        if (line == null || line.isBlank() || line.length() > MAX_LENGTH || line.contains("\n") || line.contains("<")) {
            return Optional.of("not a single short line");
        }
        String lower = line.toLowerCase(Locale.ROOT);
        String batter = TemplateCommentary.surname(f.batsman()).toLowerCase(Locale.ROOT);
        String bowler = TemplateCommentary.surname(f.bowler()).toLowerCase(Locale.ROOT);
        if (!lower.contains(batter) && !lower.contains(bowler)) {
            return Optional.of("names neither player");
        }
        if (INVENTED.matcher(line).find()) {
            return Optional.of("adds detail that was not supplied");
        }

        int total = f.batRuns() + f.extraRuns();
        Set<Integer> allowed = new HashSet<>(List.of(f.batRuns(), f.extraRuns(), total));
        // "one" is ordinary English and "zero" is true of anything not scored; neither can smuggle in a statistic.
        allowed.add(0);
        allowed.add(1);
        if (!allowed.containsAll(Numbers.in(line))) {
            return Optional.of("contains a number that is not in the delivery");
        }
        if (lower.matches("(?s).*\\b(boundary|boundaries)\\b.*") && f.batRuns() != 4 && f.batRuns() != 6 && f.extraRuns() < 4) {
            return Optional.of("claims a boundary");
        }

        // A bowler's name can look like a wicket word, so names are removed before checking.
        boolean claimsWicket = WICKET_WORDS.matcher(lower.replace(batter, "").replace(bowler, "")).find();
        if (f.isWicket() != claimsWicket) {
            return Optional.of(f.isWicket() ? "misses the wicket" : "claims a wicket");
        }
        if ("WIDE".equals(f.extraType()) != lower.contains("wide")) {
            return Optional.of("wrong about the wide");
        }
        if ("NO_BALL".equals(f.extraType()) != lower.matches("(?s).*\\bno[- ]ball\\b.*")) {
            return Optional.of("wrong about the no-ball");
        }
        if (total == 0 && lower.matches("(?s).*\\b(scores?|collects?|takes) (a )?(run|single)s?\\b.*")) {
            return Optional.of("claims runs on a scoreless ball");
        }
        return Optional.empty();
    }
}
