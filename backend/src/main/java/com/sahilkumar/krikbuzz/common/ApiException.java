package com.sahilkumar.krikbuzz.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Base for every business error that maps to an HTTP status and a stable machine-readable code. */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    /** Seconds for the Retry-After header, or null. */
    private final Long retryAfterSeconds;

    protected ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    protected ApiException(HttpStatus status, String code, String message, Long retryAfterSeconds) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
