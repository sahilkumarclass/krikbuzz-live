package com.sahilkumar.krikbuzz.auth.service;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Logout denylist. Entries expire with the token. If Redis is unreachable, checks fail open: a short outage must not
 * sign every fan out, and tokens still expire on their own.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private static final String PREFIX = "auth:revoked:";
    private final StringRedisTemplate redis;

    public void revoke(String tokenId, Instant expiresAt) {
        Duration ttl = Duration.between(Instant.now(), expiresAt);
        if (ttl.isPositive()) {
            redis.opsForValue().set(PREFIX + tokenId, "1", ttl);
        }
    }

    public boolean isRevoked(String tokenId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(PREFIX + tokenId));
        } catch (DataAccessException e) {
            log.warn("Token denylist unavailable: {}", e.getMessage());
            return false;
        }
    }
}
