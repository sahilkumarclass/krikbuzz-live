package com.sahilkumar.krikbuzz.ball.dto;

import java.time.Instant;

/** Raw columns behind a {@link BallEvent}, from either the entity just saved or a replay query. */
public record BallRow(
        String matchId, long seq, long cycleId, int innings, String battingTeamId, Integer target, int maxOvers,
        int overNumber, int deliveryNumber, String batsmanId, String nonStrikerId, String bowlerId,
        int batRuns, int extraRuns, String extraType, int totalRuns, boolean legal, boolean wicket,
        String wicketType, String dismissedId, int scoreAfter, int wicketsAfter, int legalBallsAfter,
        String nextStrikerId, String nextNonStrikerId, String nextBowlerId,
        boolean inningsCompleted, boolean matchCompleted, String commentary, Instant createdAt) {
}
