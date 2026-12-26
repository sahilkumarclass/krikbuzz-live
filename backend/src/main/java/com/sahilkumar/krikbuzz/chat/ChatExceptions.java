package com.sahilkumar.krikbuzz.chat;

import com.sahilkumar.krikbuzz.common.ApiException;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import org.springframework.http.HttpStatus;

public final class ChatExceptions {

    private ChatExceptions() {
    }

    public static class ChatRateLimitException extends RateLimitException {
        public ChatRateLimitException(long retryAfterSeconds) {
            super("CHAT_RATE_LIMITED", "You are sending messages too quickly.", retryAfterSeconds);
        }
    }

    public static class ChatModerationException extends ApiException {
        public ChatModerationException() {
            super(HttpStatus.UNPROCESSABLE_ENTITY, "MESSAGE_REJECTED",
                    "This message was not posted because it breaks the chat rules.");
        }
    }

    public static class InvalidChatMessageException extends ApiException {
        public InvalidChatMessageException(String message) {
            super(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE", message);
        }
    }
}
