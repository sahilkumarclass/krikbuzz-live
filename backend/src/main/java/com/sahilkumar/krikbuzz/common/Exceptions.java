package com.sahilkumar.krikbuzz.common;

import org.springframework.http.HttpStatus;

/** Errors shared by more than one feature. Feature-specific ones live next to their feature. */
public final class Exceptions {

    private Exceptions() {
    }

    public static class MatchNotFoundException extends ApiException {
        public MatchNotFoundException(String id) {
            super(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "No match with id '" + id + "'.");
        }
    }

    public static class InvalidSequenceException extends ApiException {
        public InvalidSequenceException() {
            super(HttpStatus.BAD_REQUEST, "INVALID_SEQUENCE", "'since' must be a non-negative integer.");
        }
    }

    public static class AiUnavailableException extends ApiException {
        public AiUnavailableException(String message) {
            super(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", message, 20L);
        }
    }

    public static class DependencyUnavailableException extends ApiException {
        public DependencyUnavailableException(String message) {
            super(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", message, 5L);
        }
    }

    public static class RateLimitException extends ApiException {
        public RateLimitException(String code, String message, long retryAfterSeconds) {
            super(HttpStatus.TOO_MANY_REQUESTS, code, message, retryAfterSeconds);
        }
    }

    public static class UnauthorizedOperationException extends ApiException {
        public UnauthorizedOperationException(String message) {
            super(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", message);
        }
    }
}
