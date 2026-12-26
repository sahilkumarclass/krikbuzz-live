package com.sahilkumar.krikbuzz.ai.commentary;

/** The complete set of facts the model may use for one ball. */
public record CommentaryFacts(long id, String batsman, String bowler, int batRuns, int extraRuns, String extraType,
                              boolean isLegal, boolean isWicket, String wicketType) {
}
