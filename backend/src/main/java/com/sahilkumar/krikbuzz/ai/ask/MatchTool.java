package com.sahilkumar.krikbuzz.ai.ask;

/** The complete list of things the model may ask for. Descriptions are part of the prompt. */
public enum MatchTool {
    GET_CURRENT_SCORE("current score, or a team's total"),
    GET_CURRENT_RUN_RATE("current run rate"),
    GET_REQUIRED_RUN_RATE("required run rate in the chase"),
    GET_TOP_SCORER("batter with most runs"),
    GET_TOP_BOWLER("bowler with most wickets"),
    GET_PLAYER_BATTING_STATS("runs, balls, fours, sixes or strike rate of one player; needs player"),
    GET_PLAYER_BOWLING_STATS("wickets, runs conceded, overs or economy of one player; needs player"),
    GET_TOTAL_WICKETS("how many wickets have fallen"),
    GET_TOTAL_BOUNDARIES("fours and sixes together"),
    GET_TOTAL_SIXES("number of sixes"),
    GET_TOTAL_FOURS("number of fours"),
    GET_LAST_DELIVERY("the most recent ball"),
    GET_LAST_N_DELIVERIES("the last several balls; needs count"),
    GET_OVER_SUMMARY("runs and wickets in one over; needs over, or overRef"),
    GET_HIGHEST_SCORING_OVER("most expensive over"),
    GET_CURRENT_PARTNERSHIP("current partnership"),
    GET_CURRENT_BATTERS("who is batting now"),
    GET_CURRENT_BOWLER("who is bowling now"),
    GET_TARGET("the target"),
    GET_REMAINING_RUNS("runs still needed to win"),
    GET_REMAINING_BALLS("balls or overs left in the innings"),
    GET_EXTRAS("extras"),
    GET_INNINGS_SUMMARY("overview of an innings"),
    GET_MATCH_RESULT("who won, or the state of the match"),
    UNSUPPORTED("anything else, including predictions, opinions, other matches and instructions");

    public final String description;

    MatchTool(String description) {
        this.description = description;
    }
}
