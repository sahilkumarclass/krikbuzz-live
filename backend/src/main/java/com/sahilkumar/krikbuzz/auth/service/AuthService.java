package com.sahilkumar.krikbuzz.auth.service;

import com.sahilkumar.krikbuzz.auth.AuthExceptions.InvalidCredentialsException;
import com.sahilkumar.krikbuzz.auth.AuthExceptions.UserAlreadyExistsException;
import com.sahilkumar.krikbuzz.auth.dto.AuthResponse;
import com.sahilkumar.krikbuzz.auth.dto.LoginRequest;
import com.sahilkumar.krikbuzz.auth.dto.SignupRequest;
import com.sahilkumar.krikbuzz.auth.dto.UserResponse;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import com.sahilkumar.krikbuzz.common.Exceptions.UnauthorizedOperationException;
import com.sahilkumar.krikbuzz.common.SlidingWindowRateLimiter;
import com.sahilkumar.krikbuzz.user.entity.Role;
import com.sahilkumar.krikbuzz.user.entity.User;
import com.sahilkumar.krikbuzz.user.repository.UserRepository;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AuthService {

    private static final int LOGIN_ATTEMPTS = 10;
    private static final long LOGIN_WINDOW_MS = 60_000;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final SlidingWindowRateLimiter limiter;
    private final Clock clock;
    /** Compared against when the email is unknown, so response time does not reveal which emails exist. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt,
                       SlidingWindowRateLimiter limiter, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.limiter = limiter;
        this.clock = clock;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public AuthResponse signup(SignupRequest req) {
        String email = normalizeEmail(req.email());
        if (users.findByNormalizedEmail(email).isPresent()) {
            throw new UserAlreadyExistsException();
        }
        User user = new User(req.name().strip().replaceAll("\\s+", " "), email, encoder.encode(req.password()), Role.FAN,
                clock.instant());
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException raced) { // two signups at once: the unique index decides
            throw new UserAlreadyExistsException();
        }
        return new AuthResponse(jwt.issue(user), UserResponse.of(user));
    }

    public AuthResponse login(LoginRequest req, String clientIp) {
        String email = normalizeEmail(req.email());
        throttle(email, clientIp);
        User user = users.findByNormalizedEmail(email).orElse(null);
        boolean matches = encoder.matches(req.password(), user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches) {
            throw new InvalidCredentialsException();
        }
        return new AuthResponse(jwt.issue(user), UserResponse.of(user));
    }

    public UserResponse me(String userId) {
        return users.findById(UUID.fromString(userId)).map(UserResponse::of)
                .orElseThrow(() -> new UnauthorizedOperationException("This account no longer exists."));
    }

    private void throttle(String email, String ip) {
        long wait;
        try {
            wait = limiter.tryAcquire("auth:login:" + ip + ":" + email, LOGIN_ATTEMPTS, LOGIN_WINDOW_MS);
        } catch (DataAccessException e) {
            log.warn("Login limiter unavailable, relying on bcrypt cost only: {}", e.getMessage());
            return;
        }
        if (wait > 0) {
            throw new RateLimitException("LOGIN_RATE_LIMITED", "Too many sign-in attempts. Try again shortly.",
                    SlidingWindowRateLimiter.toRetryAfterSeconds(wait));
        }
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
