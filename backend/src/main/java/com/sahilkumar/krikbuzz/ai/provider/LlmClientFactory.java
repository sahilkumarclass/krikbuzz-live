package com.sahilkumar.krikbuzz.ai.provider;

import com.sahilkumar.krikbuzz.config.AppProperties;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Builds the configured provider. Without a key there is no client, and AI features report themselves unavailable. */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmClientFactory {

    private static final int HTTP_TIMEOUT_MS = 45_000;

    private final AppProperties props;

    public Optional<LlmClient> create(String name) {
        AppProperties.Ai.Provider p = props.ai().providers().get(name);
        if (p == null) {
            throw new IllegalStateException("Unknown AI provider '" + name + "'; expected one of "
                    + props.ai().providers().keySet());
        }
        if (!props.ai().enabled() || isBlank(p.apiKey()) || isBlank(p.model())) {
            log.warn("AI provider {} is disabled or has no key/model: chat posting returns 503, commentary stays on "
                    + "templates, Ask the Match uses rule-based intent", name);
            return Optional.empty();
        }
        log.info("AI provider {} with model {}", name, p.model());
        // Spring AI retries ten times by default, which would defeat the gateway's time limits.
        RetryTemplate once = RetryTemplate.builder().maxAttempts(1).build();
        return Optional.of(name.equals("gemini") ? gemini(p, once) : openAiCompatible(name, p, once));
    }

    private static LlmClient gemini(AppProperties.Ai.Provider p, RetryTemplate retry) {
        Client client = Client.builder().apiKey(p.apiKey())
                .httpOptions(HttpOptions.builder().timeout(HTTP_TIMEOUT_MS).build()).build();
        GoogleGenAiChatModel model = GoogleGenAiChatModel.builder().genAiClient(client)
                .defaultOptions(GoogleGenAiChatOptions.builder().model(p.model()).build()).retryTemplate(retry).build();
        boolean supportsThinkingLevel = p.model().startsWith("gemini-3");
        return new SpringAiClient("gemini", model, maxTokens -> {
            // Headroom because Gemini counts thinking tokens against the output limit.
            GoogleGenAiChatOptions.Builder options = GoogleGenAiChatOptions.builder().model(p.model())
                    .temperature(0.4).maxOutputTokens(maxTokens + 512).responseMimeType("application/json");
            if (supportsThinkingLevel) {
                options.thinkingLevel(GoogleGenAiThinkingLevel.MINIMAL);
            }
            return options.build();
        });
    }

    /** Groq, OpenRouter and any other service that speaks the OpenAI chat completions protocol. */
    private static LlmClient openAiCompatible(String name, AppProperties.Ai.Provider p, RetryTemplate retry) {
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(3));
        http.setReadTimeout(Duration.ofMillis(HTTP_TIMEOUT_MS));
        OpenAiApi api = OpenAiApi.builder().baseUrl(p.baseUrl()).apiKey(p.apiKey())
                .restClientBuilder(RestClient.builder().requestFactory(http)).build();
        OpenAiChatModel model = OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(p.model()).build()).retryTemplate(retry).build();
        return new SpringAiClient(name, model, maxTokens -> OpenAiChatOptions.builder().model(p.model())
                .temperature(0.4).maxTokens(maxTokens)
                .responseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build()).build());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
