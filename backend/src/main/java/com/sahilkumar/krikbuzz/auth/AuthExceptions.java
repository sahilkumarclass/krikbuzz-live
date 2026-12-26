package com.sahilkumar.krikbuzz.auth;

import com.sahilkumar.krikbuzz.common.ApiException;
import org.springframework.http.HttpStatus;

public final class AuthExceptions {

    private AuthExceptions() {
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
