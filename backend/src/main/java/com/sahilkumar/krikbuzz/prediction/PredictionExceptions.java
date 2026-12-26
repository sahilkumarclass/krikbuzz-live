package com.sahilkumar.krikbuzz.prediction;

import com.sahilkumar.krikbuzz.common.ApiException;
import org.springframework.http.HttpStatus;

public final class PredictionExceptions {

    private PredictionExceptions() {
    }

    public static class PredictionLockedException extends ApiException {
        public PredictionLockedException(String message) {
            super(HttpStatus.CONFLICT, "PREDICTION_LOCKED", message);
        }
    }

    public static class DuplicatePredictionException extends ApiException {
        public DuplicatePredictionException() {
            super(HttpStatus.CONFLICT, "DUPLICATE_PREDICTION", "You have already predicted this over.");
        }
    }

    public static class InvalidPredictionBucketException extends ApiException {
        public InvalidPredictionBucketException() {
            super(HttpStatus.BAD_REQUEST, "INVALID_BUCKET", "Bucket must be one of 0-5, 6-10 or 11+.");
        }
    }

    public static class InvalidPredictionOverException extends ApiException {
        public InvalidPredictionOverException(String message) {
            super(HttpStatus.BAD_REQUEST, "INVALID_OVER", message);
        }
    }
}
