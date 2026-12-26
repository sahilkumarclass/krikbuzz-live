package com.sahilkumar.krikbuzz.prediction.dto;

import jakarta.validation.constraints.NotNull;

/** @param over one-based: over 1 is the one displayed as 0.1 to 0.6 */
public record PredictionRequest(
        @NotNull(message = "innings is required.") Integer innings,
        @NotNull(message = "over is required.") Integer over,
        @NotNull(message = "bucket is required.") String bucket) {
}
