package com.sahilkumar.krikbuzz.auth;

import com.sahilkumar.krikbuzz.common.ApiException;
import org.springframework.http.HttpStatus;

public final class AuthExceptions {

    private AuthExceptions() {
    }

    public static class InvalidVerificationException extends ApiException {
        public InvalidVerificationException() {
            super(HttpStatus.BAD_REQUEST, "INVALID_VERIFICATION",
                    "The code is incorrect or expired. Use the latest email or request a new code.");
        }
    }

    public static class EmailDeliveryException extends ApiException {
        public EmailDeliveryException() {
            super(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_UNAVAILABLE",
                    "We couldn't send a verification email. Please try again later.");
        }
    }

    public static class UserAlreadyExistsException extends ApiException {
        public UserAlreadyExistsException() {
            super(HttpStatus.CONFLICT, "USER_ALREADY_EXISTS", "An account with this email already exists.");
        }
    }

    public static class InvalidCredentialsException extends ApiException {
        public InvalidCredentialsException() {
            super(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email or password is incorrect.");
        }
    }
}
