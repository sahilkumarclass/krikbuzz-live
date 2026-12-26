package com.sahilkumar.krikbuzz.chat.dto;

import jakarta.validation.constraints.NotNull;

public record ChatRequest(@NotNull(message = "text is required.") String text) {
}
