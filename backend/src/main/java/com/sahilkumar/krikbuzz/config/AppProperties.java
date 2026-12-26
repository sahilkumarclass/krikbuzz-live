package com.sahilkumar.krikbuzz.config;

import com.sahilkumar.krikbuzz.cricket.BallGenerator;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("krikbuzz")
public record AppProperties(
        List<String> roles, List<String> frontendOrigins, Jwt jwt, Admin admin, Simulator simulator,
        Prediction prediction, Chat chat, Websocket websocket, Ai ai, Vapid vapid) {

    public record Jwt(String secret, long expirationMs) {
    }

    public record Admin(String email, String password) {
    }

    public record Simulator(boolean enabled, long intervalMs, String matchId, long seed,
                            Map<BallGenerator.Kind, Integer> weights) {
    }

    public record Prediction(int lookaheadOvers) {
    }

    public record Chat(int maxLength, int rateLimit, long rateWindowMs) {
    }

    public record Websocket(int queueCapacity, long sendTimeoutMs, long heartbeatMs, long reconcileMs,
                            int maxConnections) {
    }

    public record Ai(boolean enabled, String provider, String commentaryProvider, int askRatePerMinute,
                     Map<String, Provider> providers, Commentary commentary) {
        public record Provider(String baseUrl, String apiKey, String model) {
        }

        public record Commentary(long minIntervalMs, int dailyRequestBudget, int maxBatch, int maxAttempts,
                                 int maxAgeHours) {
            /** Spreads the daily budget evenly so commentary can never starve moderation of quota. */
            public long pacedIntervalMs() {
                return dailyRequestBudget <= 0 ? minIntervalMs
                        : Math.max(minIntervalMs, 86_400_000L / dailyRequestBudget);
            }
        }
    }

    public record Vapid(String publicKey, String privateKey, String subject) {
        public boolean configured() {
            return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
        }
    }
}
