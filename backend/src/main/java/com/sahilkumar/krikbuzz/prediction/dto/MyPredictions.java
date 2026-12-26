package com.sahilkumar.krikbuzz.prediction.dto;

import com.sahilkumar.krikbuzz.leaderboard.LeaderboardEntry;
import java.util.List;

/** @param standing null until the first of the fan's predictions is settled */
public record MyPredictions(List<PredictionResponse> predictions, LeaderboardEntry standing) {
}
