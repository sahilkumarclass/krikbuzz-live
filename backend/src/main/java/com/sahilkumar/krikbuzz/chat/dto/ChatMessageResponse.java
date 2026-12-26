package com.sahilkumar.krikbuzz.chat.dto;

import java.time.Instant;

/** Same shape from REST and in the {@code chat} WebSocket event, so clients deduplicate on {@code id}. */
public record ChatMessageResponse(String type, String matchId, long id, String userId, String userName, String text,
                                  Instant createdAt) {
}
