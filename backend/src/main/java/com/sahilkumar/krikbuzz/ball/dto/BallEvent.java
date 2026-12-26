package com.sahilkumar.krikbuzz.ball.dto;

import com.sahilkumar.krikbuzz.player.PlayerRef;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;

/**
 * One delivery, identical in the live feed, WebSocket replay and REST history.
 *
 * @param over       completed overs before this ball (cricket notation: over 12, ball 3 is "12.3")
 * @param overNumber one-based over, as used by predictions
 * @param after      who is at the crease once this ball is done
 */
@JsonPropertyOrder({"type", "matchId", "seq"})
public record BallEvent(
        String type, String matchId, long seq, long cycleId, int innings, int over, int ball,
        int overNumber, int deliveryInOver, String battingTeamId,
        PlayerRef batsman, PlayerRef nonStriker, PlayerRef bowler,
        int batRuns, int extraRuns, String extraType, int totalRuns,
        boolean isLegal, boolean isWicket, String wicketType, PlayerRef dismissed,
        Score score, Integer target, After after, boolean inningsCompleted, boolean matchCompleted,
        Prediction prediction, String commentary, String commentarySource, Instant timestamp) {

    public record Score(int runs, int wickets, int legalBalls, String overs, double runRate) {
    }

    public record After(PlayerRef striker, PlayerRef nonStriker, PlayerRef bowler) {
    }

    /** The over that can be predicted once this ball has been bowled. */
    public record Prediction(Integer innings, Integer over, boolean open) {
    }
}
