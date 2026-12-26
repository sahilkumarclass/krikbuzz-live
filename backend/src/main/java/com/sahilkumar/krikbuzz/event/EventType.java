package com.sahilkumar.krikbuzz.event;

/** Outbound event names and the Redis channel suffix each travels on. */
public enum EventType {
    BALL("ball", "balls"),
    COMMENTARY("commentary", "commentary"),
    CHAT("chat", "chat"),
    LEADERBOARD("leaderboard", "leaderboard"),
    PREDICTION_OPEN("prediction_open", "events"),
    PREDICTION_LOCKED("prediction_locked", "events"),
    OVER_COMPLETED("over_completed", "events"),
    INNINGS_COMPLETED("innings_completed", "events"),
    INNINGS_SUMMARY("innings_summary", "events"),
    MATCH_COMPLETED("match_completed", "events"),
    MATCH_RESTARTED("match_restarted", "events");

    public final String wireName;
    public final String channel;

    EventType(String wireName, String channel) {
        this.wireName = wireName;
        this.channel = channel;
    }
}
