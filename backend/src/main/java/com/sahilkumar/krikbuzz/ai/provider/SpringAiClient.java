package com.sahilkumar.krikbuzz.ai.provider;

import java.util.List;
import java.util.function.IntFunction;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

/** Works with any Spring AI {@link ChatModel}; only the options differ between providers. */
public record SpringAiClient(String providerName, ChatModel model, IntFunction<ChatOptions> optionsForMaxTokens)
        implements LlmClient {

    @Override
    public String complete(String system, String user, int maxTokens) {
        ChatResponse response = model.call(new Prompt(
                List.of(new SystemMessage(system), new UserMessage(user)), optionsForMaxTokens.apply(maxTokens)));
        String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
        if (text == null || text.isBlank()) {
            throw new IllegalStateException("Empty reply from " + providerName);
        }
        return text;
    }
}
