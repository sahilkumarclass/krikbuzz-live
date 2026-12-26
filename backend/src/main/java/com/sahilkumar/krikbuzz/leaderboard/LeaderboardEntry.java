package com.sahilkumar.krikbuzz.leaderboard;

public record LeaderboardEntry(long rank, String userId, String name, int points, int correctPredictions,
                               int nearPredictions, int totalPredictions) {
}
