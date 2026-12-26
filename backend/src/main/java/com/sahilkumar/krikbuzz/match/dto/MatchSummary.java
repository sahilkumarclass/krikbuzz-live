package com.sahilkumar.krikbuzz.match.dto;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent.Score;
import com.sahilkumar.krikbuzz.team.TeamRef;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Everything a match card needs. {@link MatchSnapshot} embeds it, so both endpoints agree field by field. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MatchSummary(
        String id, String format, boolean simulated, String status, TeamRef teamA, TeamRef teamB,
        Long cycleId, Integer cycleNumber, int maxOvers, long latestSeq, int currentInnings,
        TeamRef battingTeam, TeamRef bowlingTeam, Score score, int legalBalls, String currentOver,
        Integer target, Integer runsRequired, int ballsRemaining, Double requiredRunRate,
        Integer nextPredictableInnings, Integer nextPredictableOver, boolean predictionOpen, String result) {
}
