package com.sahilkumar.krikbuzz.chat.service;

import com.sahilkumar.krikbuzz.chat.ChatExceptions.ChatModerationException;
import com.sahilkumar.krikbuzz.chat.ChatExceptions.ChatRateLimitException;
import com.sahilkumar.krikbuzz.chat.ChatExceptions.InvalidChatMessageException;
import com.sahilkumar.krikbuzz.chat.dto.ChatMessageResponse;
import com.sahilkumar.krikbuzz.common.Exceptions.DependencyUnavailableException;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.common.SlidingWindowRateLimiter;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Not transactional: the moderation call must not hold a database connection. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final int MAX_PAGE = 100;

    private final AppProperties props;
    private final MatchRepository matches;
    private final SlidingWindowRateLimiter limiter;
    private final LocalAbuseFilter localFilter;
    private final ModerationService moderation;
    private final ChatStore store;
    private final MeterRegistry metrics;

    public ChatMessageResponse post(String matchId, UUID userId, String userName, String rawText) {
        String text = normalize(rawText);
        if (text.isEmpty()) {
            throw new InvalidChatMessageException("Write a message first.");
        }
        if (text.length() > props.chat().maxLength()) {
            throw new InvalidChatMessageException("Messages can be at most " + props.chat().maxLength() + " characters.");
        }
        requireMatch(matchId);
        acquireSlot(matchId, userId);

        if (localFilter.isObviousAbuse(text)) {
            reject(userId, "LOCAL_FILTER");
        }
        ModerationService.Verdict verdict = moderation.moderate(text);
        if (!verdict.allowed()) {
            reject(userId, verdict.category());
        }
        ChatMessageResponse saved = store.saveApproved(matchId, userId, userName, text);
        metrics.counter("chat_messages").increment();
        return saved;
    }

    public List<ChatMessageResponse> history(String matchId, Long before, int limit) {
        requireMatch(matchId);
        return store.page(matchId, before == null ? Long.MAX_VALUE : before, Math.clamp(limit, 1, MAX_PAGE));
    }

    /** Every attempt counts, including rejected ones, so abuse cannot be retried freely or run up AI cost. */
    private void acquireSlot(String matchId, UUID userId) {
        long wait;
        try {
            wait = limiter.tryAcquire("chat:rate:" + matchId + ":" + userId, props.chat().rateLimit(),
                    props.chat().rateWindowMs());
        } catch (DataAccessException e) {
            throw new DependencyUnavailableException("Chat is temporarily unavailable. Please try again.");
        }
        if (wait > 0) {
            metrics.counter("chat_rate_limits").increment();
            throw new ChatRateLimitException(SlidingWindowRateLimiter.toRetryAfterSeconds(wait));
        }
    }

    private void reject(UUID userId, String category) {
        metrics.counter("chat_rejections", "category", category).increment();
        log.info("Chat message rejected userId={} category={}", userId, category);
        throw new ChatModerationException();
    }

    private void requireMatch(String matchId) {
        if (!matches.existsById(matchId)) {
            throw new MatchNotFoundException(matchId);
        }
    }

    /** Collapses whitespace and drops control and zero-width characters, which are used to disguise words. */
    static String normalize(String text) {
        return text.replaceAll("[\\p{Cc}\\s]+", " ").replaceAll("[\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060\\uFEFF]", "").strip();
    }
}
