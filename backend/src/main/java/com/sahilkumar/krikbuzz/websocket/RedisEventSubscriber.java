package com.sahilkumar.krikbuzz.websocket;

import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Receives {@code match:<id>:<channel>} messages and hands them to the local rooms. */
@Slf4j
@Component
@ConditionalOnRole("api")
@RequiredArgsConstructor
class RedisEventSubscriber implements MessageListener {

    private final MatchBroadcastService broadcast;
    private final ObjectMapper mapper;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        String matchId = channel.substring("match:".length(), channel.lastIndexOf(':'));
        try {
            if (channel.endsWith(":balls")) {
                JsonNode ball = mapper.readTree(json);
                broadcast.onBall(matchId, ball.path("seq").asLong(), json);
                broadcast.recordLatency(Instant.parse(ball.path("timestamp").asText()));
            } else {
                broadcast.onEvent(matchId, json);
            }
        } catch (Exception e) { // the reconciler recovers balls; one bad message must not stop the feed
            log.warn("Dropped message on {}: {}", channel, e.toString());
        }
    }

    @Configuration
    @ConditionalOnRole("api")
    static class SubscriptionConfig {

        /**
         * One dispatch thread keeps events in publish order. Startup is left to {@link SubscriptionSupervisor}, so an
         * instance can boot, and serve balls through reconciliation, while Redis is down.
         */
        @Bean
        RedisMessageListenerContainer redisContainer(RedisConnectionFactory factory, RedisEventSubscriber subscriber) {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer() {
                @Override
                public boolean isAutoStartup() {
                    return false;
                }
            };
            container.setConnectionFactory(factory);
            container.addMessageListener(subscriber, new PatternTopic("match:*"));
            container.setTaskExecutor(new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(10_000),
                    r -> new Thread(r, "redis-events"), new ThreadPoolExecutor.DiscardOldestPolicy()));
            container.setSubscriptionExecutor(new org.springframework.core.task.SimpleAsyncTaskExecutor("redis-sub-"));
            container.setRecoveryInterval(1000);
            return container;
        }
    }

    /** Starts the subscription and restarts it if it ever stops listening. */
    @Slf4j
    @Component
    @ConditionalOnRole("api")
    static class SubscriptionSupervisor {

        private final RedisMessageListenerContainer container;
        private final Counter failures;

        SubscriptionSupervisor(RedisMessageListenerContainer container, MeterRegistry metrics) {
            this.container = container;
            this.failures = Counter.builder("redis_connection_failures").register(metrics);
        }

        @Scheduled(fixedDelay = 1000)
        void ensureListening() {
            if (container.isRunning()) {
                return;
            }
            try {
                container.start();
                log.info("Subscribed to match events");
            } catch (RuntimeException e) {
                failures.increment();
                log.warn("Redis subscription failed, balls continue through reconciliation: {}", e.getMessage());
            }
        }
    }
}
