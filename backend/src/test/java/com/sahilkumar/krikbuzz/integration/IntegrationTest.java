package com.sahilkumar.krikbuzz.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahilkumar.krikbuzz.ai.provider.LlmClient;
import com.sahilkumar.krikbuzz.ai.provider.LlmClientFactory;
import com.sahilkumar.krikbuzz.auth.service.JwtService;
import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Trigger;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.cricket.BallGenerator;
import com.sahilkumar.krikbuzz.cricket.DeliveryGenerator;
import com.sahilkumar.krikbuzz.cricket.DeliveryOutcome;
import com.sahilkumar.krikbuzz.match.dto.MatchSnapshot;
import com.sahilkumar.krikbuzz.match.service.MatchQueryService;
import com.sahilkumar.krikbuzz.user.entity.Role;
import com.sahilkumar.krikbuzz.user.entity.User;
import com.sahilkumar.krikbuzz.user.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BinaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/** One application context on real PostgreSQL and Redis. The scheduler is off; tests bowl each ball themselves. */
@org.springframework.test.context.ActiveProfiles("simulator-test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "krikbuzz.roles=api,simulator,ai-worker,outbox", "krikbuzz.simulator.enabled=false", "krikbuzz.jwt.secret=" + IntegrationTest.SECRET,
        "krikbuzz.admin.email=admin@test.local", "krikbuzz.admin.password=integration-admin", "management.server.port=0",
        "krikbuzz.ai.commentary.daily-request-budget=0", "krikbuzz.ai.commentary.min-interval-ms=100",
        "resilience4j.timelimiter.instances.ask.timeout-duration=700ms",
        "resilience4j.circuitbreaker.configs.default.wait-duration-in-open-state=300ms"})
@Import(IntegrationTest.Doubles.class)
abstract class IntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String MATCH = "demo";

    /** Plays scripted outcomes first, then seeded random ones. */
    static class ScriptedGenerator implements DeliveryGenerator {
        final Queue<DeliveryOutcome> script = new ConcurrentLinkedQueue<>();
        volatile boolean broken;
        private final BallGenerator random;

        ScriptedGenerator(AppProperties props) {
            this.random = new BallGenerator(new Random(7), props.simulator().weights());
        }

        @Override
        public DeliveryOutcome next() {
            if (broken) {
                throw new IllegalStateException("scripted failure");
            }
            DeliveryOutcome o = script.poll();
            return o == null ? random.next() : o;
        }
    }

    static class FakeLlm implements LlmClient {
        static final BinaryOperator<String> DOWN = (s, u) -> {
            throw new IllegalStateException("provider down");
        };
        volatile BinaryOperator<String> reply = DOWN;

        @Override
        public String providerName() {
            return "fake";
        }

        @Override
        public String complete(String system, String user, int maxTokens) {
            return reply.apply(system, user);
        }
    }

    @TestConfiguration
    static class Doubles {
        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return new PostgreSQLContainer<>("postgres:17-alpine");
        }

        @Bean
        @ServiceConnection(name = "redis")
        GenericContainer<?> redis() {
            return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
        }

        @Bean
        @Primary
        ScriptedGenerator scriptedGenerator(AppProperties props) {
            return new ScriptedGenerator(props);
        }

        @Bean
        FakeLlm fakeLlm() {
            return new FakeLlm();
        }

        @Bean
        @Primary
        LlmClientFactory fakeLlmFactory(AppProperties props, FakeLlm llm) {
            return new LlmClientFactory(props) {
                @Override
                public Optional<LlmClient> create(String name) {
                    return Optional.of(llm);
                }
            };
        }
    }

    record Fan(UUID id, String token) {
    }

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired BallDeliveryService deliveries;
    @Autowired MatchQueryService matches;
    @Autowired ScriptedGenerator generator;
    @Autowired FakeLlm llm;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    @BeforeEach
    void resetDoubles() {
        generator.script.clear();
        generator.broken = false;
        llm.reply = FakeLlm.DOWN;
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    BallEvent bowl(DeliveryOutcome... outcomes) {
        BallEvent last = null;
        for (DeliveryOutcome o : outcomes) {
            generator.script.add(o);
            last = deliveries.deliver(MATCH, Trigger.ADMIN).ball();
        }
        return last;
    }

    BallEvent bowlRandom() {
        return deliveries.deliver(MATCH, Trigger.ADMIN).ball();
    }

    /** Finishes the current match, so the next ball starts a new one at over 1. */
    void finishMatch() {
        while (!bowlRandom().matchCompleted()) {
            // keep bowling
        }
    }

    MatchSnapshot snapshot() {
        return matches.snapshot(MATCH);
    }

    ResponseEntity<JsonNode> call(HttpMethod method, String path, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    // Seed verified fans directly for match tests that need many accounts from one test IP.
    Fan fan() {
        User user = new User("Fan", UUID.randomUUID() + "@test.local", "no-login", Role.FAN, Instant.now());
        user.verifyEmail(Instant.now());
        users.saveAndFlush(user);
        return new Fan(user.getId(), jwt.issue(user).getTokenValue());
    }

    long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    /** Runs the tasks at the same moment and returns every result. */
    static <T> List<T> race(int threads, Callable<T> task) throws Exception {
        List<Callable<T>> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(task);
        }
        return race(tasks);
    }

    static <T> List<T> race(List<Callable<T>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<T>> futures = tasks.stream().map(t -> pool.submit(() -> {
                start.await();
                return t.call();
            })).toList();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        }
    }
}
