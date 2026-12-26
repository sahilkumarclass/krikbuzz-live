package com.sahilkumar.krikbuzz.ball.service;

import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Plain factual line shown until the AI line for a ball exists. Always labelled TEMPLATE, never passed off as AI. */
@Component
@RequiredArgsConstructor
public class TemplateCommentary {

    private final SquadDirectory squads;

    public String describe(BallRow b) {
        String batter = surname(squads.name(b.batsmanId()));
        String bowler = surname(squads.name(b.bowlerId()));
        if (b.wicket()) {
            String how = b.wicketType().replace('_', ' ').toLowerCase(Locale.ROOT);
            return b.wicketType().equals("RUN_OUT")
                    ? "OUT! " + batter + " is run out."
                    : "OUT! " + batter + " is " + how + " off the bowling of " + bowler + ".";
        }
        if (b.extraType() != null) {
            return switch (b.extraType()) {
                case "WIDE" -> "Wide from " + bowler + ", " + runs(b.extraRuns()) + " added.";
                case "NO_BALL" -> "No-ball from " + bowler
                        + (b.batRuns() > 0 ? ", and " + batter + " scores " + b.batRuns() + "." : ".");
                case "BYE" -> runs(b.extraRuns()) + " in byes off " + bowler + ".";
                default -> runs(b.extraRuns()) + " in leg byes off " + bowler + ".";
            };
        }
        return switch (b.batRuns()) {
            case 0 -> "No run. " + bowler + " to " + batter + ".";
            case 4 -> "FOUR! " + batter + " finds the boundary off " + bowler + ".";
            case 6 -> "SIX! " + batter + " takes " + bowler + " for six.";
            default -> batter + " takes " + runs(b.batRuns()) + " off " + bowler + ".";
        };
    }

    private static String runs(int n) {
        return n + (n == 1 ? " run" : " runs");
    }

    public static String surname(String fullName) {
        return fullName.substring(fullName.lastIndexOf(' ') + 1);
    }
}
