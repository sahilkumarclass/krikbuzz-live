package com.sahilkumar.krikbuzz.chat.controller;

import com.sahilkumar.krikbuzz.chat.dto.ChatMessageResponse;
import com.sahilkumar.krikbuzz.chat.dto.ChatRequest;
import com.sahilkumar.krikbuzz.chat.service.ChatService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches/{id}/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chat;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearer")
    ChatMessageResponse post(@PathVariable String id, @AuthenticationPrincipal Jwt jwt,
                             @Valid @RequestBody ChatRequest req) {
        return chat.post(id, UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("name"), req.text());
    }

    /** Oldest first. Pass the smallest id seen as {@code before} to load earlier messages. */
    @GetMapping
    Map<String, List<ChatMessageResponse>> history(@PathVariable String id, @RequestParam(required = false) Long before,
                                                   @RequestParam(defaultValue = "50") int limit) {
        return Map.of("messages", chat.history(id, before, limit));
    }
}
