package com.sahilkumar.krikbuzz.common;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Rolling-window limiter shared by all instances. The Lua script is atomic and uses the Redis clock,
 * so neither concurrent requests nor clock skew between instances can exceed the limit.
 */
@Component
@RequiredArgsConstructor
public class SlidingWindowRateLimiter {

    private static final RedisScript<Long> SCRIPT = RedisScript.of("""
            local t = redis.call('TIME')
            local now = t[1] * 1000 + math.floor(t[2] / 1000)
            local window = tonumber(ARGV[1])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then
              local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
              return math.max(1, tonumber(oldest[2]) + window - now)
            end
            redis.call('ZADD', KEYS[1], now, ARGV[3])
            redis.call('PEXPIRE', KEYS[1], window)
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    /** @return 0 when admitted, otherwise milliseconds until a slot frees up */
    public long tryAcquire(String key, int limit, long windowMs) {
        Long wait = redis.execute(SCRIPT, List.of(key), String.valueOf(windowMs), String.valueOf(limit),
                UUID.randomUUID().toString());
        return wait == null ? 0 : wait;
    }

    public static long toRetryAfterSeconds(long waitMs) {
        return (waitMs + 999) / 1000;
    }
}
