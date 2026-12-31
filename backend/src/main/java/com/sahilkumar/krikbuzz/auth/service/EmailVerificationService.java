package com.sahilkumar.krikbuzz.auth.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahilkumar.krikbuzz.auth.AuthExceptions.InvalidVerificationException;
import com.sahilkumar.krikbuzz.auth.dto.VerificationRequired;
import com.sahilkumar.krikbuzz.common.Exceptions.DependencyUnavailableException;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import com.sahilkumar.krikbuzz.common.SlidingWindowRateLimiter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {
    static final int TTL_SECONDS = 600;
    static final int RESEND_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** For signups only a bcrypt hash is staged. For existing fans only the account ID is needed. */
    record Pending(UUID userId, String name, String passwordHash) {}

    private final VerificationMailer mailer;
    private final SlidingWindowRateLimiter limiter;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final SecretKey jwtKey;

    // A resend may replace only the original, still-pending challenge. Never resurrect a consumed code.
    private static final RedisScript<Long> STORE = RedisScript.of("""
            if ARGV[1] ~= '' and redis.call('HGET', KEYS[1], 'id') ~= ARGV[1] then return 0 end
            redis.call('HSET', KEYS[1], 'id', ARGV[2], 'digest', ARGV[3], 'pending', ARGV[4], 'tries', ARGV[5])
            redis.call('EXPIRE', KEYS[1], ARGV[6])
            return 1
            """, Long.class);

    // Bind each attempt to its requesting browser's challenge. Compare, decrement and consume atomically.
    private static final RedisScript<String> CONSUME = RedisScript.of("""
            if redis.call('HGET', KEYS[1], 'id') ~= ARGV[1] then return nil end
            if tonumber(redis.call('HGET', KEYS[1], 'tries')) <= 0 then return nil end
            if redis.call('HGET', KEYS[1], 'digest') ~= ARGV[2] then
              redis.call('HINCRBY', KEYS[1], 'tries', -1)
              return nil
            end
            local pending = redis.call('HGET', KEYS[1], 'pending')
            redis.call('DEL', KEYS[1])
            return pending
            """, String.class);

    VerificationRequired begin(String email, Pending pending, String ip) {
        try {
            return send(email, ip, "", json.writeValueAsString(pending));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot prepare email verification.");
        }
    }

    VerificationRequired resend(String email, UUID id, String ip) {
        try {
            List<Object> fields = redis.opsForHash().multiGet(key(email), List.of("id", "pending"));
            if (!id.toString().equals(fields.get(0)) || fields.get(1) == null) throw new InvalidVerificationException();
            return send(email, ip, id.toString(), (String) fields.get(1));
        } catch (DataAccessException e) {
            throw unavailable();
        }
    }

    private VerificationRequired send(String email, String ip, String previousId, String payload) {
        String key = key(email);
        try {
            limit(key + ":cooldown", 1, RESEND_SECONDS);
            limit(key + ":hour", 5, 3600);
            limit("auth:email:ip:" + ip, 30, 3600);
            UUID id = UUID.randomUUID();
            String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
            // Keep the previous code usable if SMTP rejects a resend.
            mailer.send(email, code, TTL_SECONDS / 60);
            Long stored = redis.execute(STORE, List.of(key), previousId, id.toString(),
                    digest("code:" + id + ":" + code), payload, String.valueOf(MAX_ATTEMPTS), String.valueOf(TTL_SECONDS));
            if (!Long.valueOf(1).equals(stored)) throw new InvalidVerificationException();
            return new VerificationRequired(id, email, TTL_SECONDS, RESEND_SECONDS);
        } catch (DataAccessException e) {
            throw unavailable();
        }
    }

    Pending consume(String email, UUID id, String code) {
        try {
            String value = redis.execute(CONSUME, List.of(key(email)), id.toString(), digest("code:" + id + ":" + code));
            if (value == null) throw new InvalidVerificationException();
            return json.readValue(value, Pending.class);
        } catch (DataAccessException | JsonProcessingException e) {
            throw unavailable();
        }
    }

    private void limit(String key, int max, int seconds) {
        long wait = limiter.tryAcquire(key, max, seconds * 1000L);
        if (wait > 0) {
            throw new RateLimitException("EMAIL_RATE_LIMITED", "Too many requests. Wait before requesting a new code.",
                    SlidingWindowRateLimiter.toRetryAfterSeconds(wait));
        }
    }

    private String key(String email) {
        return "auth:email:" + digest("address:" + email);
    }

    // Separate this use of the application secret from JWT signing and keep raw codes out of Redis.
    private String digest(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(jwtKey);
            return HexFormat.of().formatHex(mac.doFinal(("krikbuzz:email-verification:v1:" + input)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to initialize email verification.", e);
        }
    }

    private static DependencyUnavailableException unavailable() {
        return new DependencyUnavailableException("Email verification is temporarily unavailable. Please try again.");
    }
}
