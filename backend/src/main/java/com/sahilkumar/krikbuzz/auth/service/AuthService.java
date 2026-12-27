package com.sahilkumar.krikbuzz.auth.service;

import com.sahilkumar.krikbuzz.auth.AuthExceptions.InvalidCredentialsException;
import com.sahilkumar.krikbuzz.auth.AuthExceptions.InvalidVerificationException;
import com.sahilkumar.krikbuzz.auth.AuthExceptions.UserAlreadyExistsException;
import com.sahilkumar.krikbuzz.auth.dto.AuthResponse;
import com.sahilkumar.krikbuzz.auth.dto.LoginRequest;
import com.sahilkumar.krikbuzz.auth.dto.LoginResult;
import com.sahilkumar.krikbuzz.auth.dto.ResendVerificationRequest;
import com.sahilkumar.krikbuzz.auth.dto.SignupRequest;
import com.sahilkumar.krikbuzz.auth.dto.UserResponse;
import com.sahilkumar.krikbuzz.auth.dto.VerificationRequired;
import com.sahilkumar.krikbuzz.auth.dto.VerifyEmailRequest;
import com.sahilkumar.krikbuzz.auth.service.EmailVerificationService.Pending;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import com.sahilkumar.krikbuzz.common.Exceptions.UnauthorizedOperationException;
import com.sahilkumar.krikbuzz.common.SlidingWindowRateLimiter;
import com.sahilkumar.krikbuzz.user.entity.Role;
import com.sahilkumar.krikbuzz.user.entity.User;
import com.sahilkumar.krikbuzz.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final EmailVerificationService verification;
    /** Compared against when the email is unknown, so response time does not reveal which emails exist. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt,
                       SlidingWindowRateLimiter limiter, Clock clock, EmailVerificationService verification) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.limiter = limiter;
        this.clock = clock;
        this.verification = verification;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public VerificationRequired signup(SignupRequest req, String clientIp) {
        String email = normalizeEmail(req.email());
        if (users.findByNormalizedEmail(email).isPresent()) {
            throw new UserAlreadyExistsException();
        }
        String name = req.name().strip().replaceAll("\\s+", " ");
        return verification.begin(email, new Pending(null, name, encoder.encode(req.password())), clientIp);
    }

    public LoginResult login(LoginRequest req, String clientIp) {
        String email = normalizeEmail(req.email());
        throttle(email, clientIp);
        if (req.password().getBytes(StandardCharsets.UTF_8).length > 72) throw new InvalidCredentialsException();
        User user = users.findByNormalizedEmail(email).orElse(null);
        boolean matches = encoder.matches(req.password(), user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches) {
            throw new InvalidCredentialsException();
        }
        if (user.getRole() == Role.FAN && user.getEmailVerifiedAt() == null) {
            return verification.begin(email, new Pending(user.getId(), null, null), clientIp);
        }
        return session(user);
    }

    public VerificationRequired resend(ResendVerificationRequest req, String clientIp) {
        return verification.resend(normalizeEmail(req.email()), req.verificationId(), clientIp);
    }

    @Transactional
    public AuthResponse verify(VerifyEmailRequest req) {
        String email = normalizeEmail(req.email());
        Pending pending = verification.consume(email, req.verificationId(), req.code());
        User user;
        if (pending.userId() == null) {
            user = new User(pending.name(), email, pending.passwordHash(), Role.FAN, clock.instant());
            user.verifyEmail(clock.instant());
            try {
                users.saveAndFlush(user);
            } catch (DataIntegrityViolationException raced) {
                throw new UserAlreadyExistsException();
            }
        } else {
            user = users.findByNormalizedEmail(email)
                    .filter(u -> u.getId().equals(pending.userId()) && u.getRole() == Role.FAN && u.getEmailVerifiedAt() == null)
                    .orElseThrow(InvalidVerificationException::new);
            user.verifyEmail(clock.instant());
        }
        return session(user);
    }

    private AuthResponse session(User user) {
        var token = jwt.issue(user);
        return new AuthResponse(token.getTokenValue(), UserResponse.of(user), token.getExpiresAt());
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
