package com.sahilkumar.krikbuzz.match.dto;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;
import java.util.List;

/**
 * A consistent view of the match as of {@code latestSeq}: applying every later ball in order reproduces the live state.
 */
public record MatchSnapshot(
        @JsonUnwrapped MatchSummary summary, List<InningsCard> innings, List<BallEvent> recentBalls,
        String lastResult, Instant serverTime) {
}
