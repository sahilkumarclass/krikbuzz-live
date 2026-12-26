package com.sahilkumar.krikbuzz.ai;

import com.sahilkumar.krikbuzz.ai.provider.LlmClient;
import com.sahilkumar.krikbuzz.ai.provider.LlmClientFactory;
import com.sahilkumar.krikbuzz.common.Exceptions.AiUnavailableException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The only way to reach a model. Each use case has its own circuit breaker, bulkhead and time limit, so commentary
 * running out of quota cannot take chat moderation down with it.
 */
@Slf4j
@Service
public class LlmGateway {

    public enum UseCase {
        MODERATION, ASK, COMMENTARY, SUMMARY;

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Optional<LlmClient> interactive;
    private final Optional<LlmClient> commentary;
    private final CircuitBreakerRegistry breakers;
    private final BulkheadRegistry bulkheads;
    private final RetryRegistry retries;
    private final TimeLimiterRegistry limits;
    private final MeterRegistry metrics;
    /** Calls only wait on the network; the bulkheads bound how many there can be. */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    public LlmGateway(LlmClientFactory factory, AppProperties props, CircuitBreakerRegistry breakers,
                      BulkheadRegistry bulkheads, RetryRegistry retries, TimeLimiterRegistry limits, MeterRegistry metrics) {
        this.breakers = breakers;
        this.bulkheads = bulkheads;
        this.retries = retries;
        this.limits = limits;
        this.metrics = metrics;
        this.interactive = factory.create(props.ai().provider());
        String other = props.ai().commentaryProvider();
        this.commentary = other == null || other.isBlank() || other.equals(props.ai().provider())
                ? interactive : factory.create(other);
    }

    public boolean isConfigured(UseCase useCase) {
        return clientFor(useCase).isPresent();
    }

    /** False while the circuit is open, so background work can wait instead of failing jobs it has not tried. */
    public boolean isAvailable(UseCase useCase) {
        return isConfigured(useCase) && breakers.circuitBreaker(useCase.key()).getState() != CircuitBreaker.State.OPEN;
    }

    /** @throws AiUnavailableException for every failure: not configured, timeout, rate limit, open circuit */
    public String call(UseCase useCase, String system, String user, int maxTokens) {
        LlmClient client = clientFor(useCase).orElseThrow(() -> new AiUnavailableException("AI is not available right now."));
        String key = useCase.key();
        TimeLimiter limit = limits.timeLimiter(key);
        Callable<String> attempt = () -> limit.executeFutureSupplier(
                () -> executor.submit(() -> client.complete(system, user, maxTokens)));
        Callable<String> guarded = Retry.decorateCallable(retries.retry(key),
                Bulkhead.decorateCallable(bulkheads.bulkhead(key),
                        CircuitBreaker.decorateCallable(breakers.circuitBreaker(key), attempt)));
        Timer.Sample sample = Timer.start(metrics);
        metrics.counter("ai_requests", "use_case", key).increment();
        try {
            return guarded.call();
        } catch (Exception e) {
            metrics.counter("ai_failures", "use_case", key).increment();
            // Provider errors can echo the request, so only the type and a short message are logged.
            log.warn("AI call failed useCase={} provider={} error={}", key, client.providerName(), abbreviate(e.toString()));
            throw new AiUnavailableException("AI is not available right now. Please try again shortly.");
        } finally {
            sample.stop(Timer.builder("ai_request_latency").tag("use_case", key).register(metrics));
        }
    }

    private Optional<LlmClient> clientFor(UseCase useCase) {
        return useCase == UseCase.COMMENTARY ? commentary : interactive;
    }

    private static String abbreviate(String s) {
        return s.length() <= 200 ? s : s.substring(0, 200) + "...";
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
