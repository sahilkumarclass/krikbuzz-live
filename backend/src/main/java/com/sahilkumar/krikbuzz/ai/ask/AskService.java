package com.sahilkumar.krikbuzz.ai.ask;

import com.sahilkumar.krikbuzz.ai.LlmGateway;
import com.sahilkumar.krikbuzz.ai.LlmGateway.UseCase;
import com.sahilkumar.krikbuzz.common.Exceptions.AiUnavailableException;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import com.sahilkumar.krikbuzz.common.SlidingWindowRateLimiter;
import com.sahilkumar.krikbuzz.config.AppProperties;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskService {

    /** @param resolvedBy AI, or RULES when the model was unreachable and keyword routing chose the tool */
    public record AskResponse(String answer, String tool, String resolvedBy, long asOfSeq) {
    }

    private final AppProperties props;
    private final SlidingWindowRateLimiter limiter;
    private final LlmGateway llm;
    private final LlmIntentResolver llmResolver;
    private final RuleIntentResolver ruleResolver;
    private final MatchFactsService facts;

    public AskResponse ask(String matchId, UUID userId, String question) {
        boolean mentionsPlayer = facts.mentionsPlayer(matchId, question); // also rejects unknown matches first
        throttle(userId);
        ToolCall call;
        String resolvedBy = "AI";
        try {
            call = llmResolver.resolve(question);
        } catch (AiUnavailableException e) {
            call = ruleResolver.resolve(question, mentionsPlayer);
            resolvedBy = "RULES";
        }
        MatchFactsService.Answer answer = facts.answer(matchId, question, call);
        log.info("Ask matchId={} tool={} resolvedBy={} seq={}", matchId, call.tool(), resolvedBy, answer.asOfSeq());
        return new AskResponse(answer.text(), call.tool().name(), resolvedBy, answer.asOfSeq());
    }

    private void throttle(UUID userId) {
        if (!llm.isConfigured(UseCase.ASK)) {
            return;
        }
        long wait;
        try {
            wait = limiter.tryAcquire("ai:rate:" + userId, props.ai().askRatePerMinute(), 60_000);
        } catch (DataAccessException e) {
            log.warn("Ask limiter unavailable: {}", e.getMessage());
            return;
        }
        if (wait > 0) {
            throw new RateLimitException("ASK_RATE_LIMITED", "You have asked a lot of questions. Try again shortly.",
                    SlidingWindowRateLimiter.toRetryAfterSeconds(wait));
        }
    }
}
