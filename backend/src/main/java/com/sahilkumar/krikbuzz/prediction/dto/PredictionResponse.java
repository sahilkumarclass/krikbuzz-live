package com.sahilkumar.krikbuzz.prediction.dto;

import java.time.Instant;

public record PredictionResponse(long id, long cycleId, int innings, int over, String bucket, String status,
                                 Integer actualRuns, String actualBucket, Integer points, Instant createdAt,
                                 Instant settledAt) {
}
