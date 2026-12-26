package com.sahilkumar.krikbuzz.ai.ask;

import com.sahilkumar.krikbuzz.ai.ask.AskService.AskResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Profile("simulator-test")
@RestController
@RequiredArgsConstructor
public class AskController {

    public record AskRequest(
            @NotBlank(message = "Ask a question first.")
            @Size(max = 300, message = "Questions can be at most 300 characters.") String question) {
    }

    private final AskService ask;

    @PostMapping("/api/matches/{id}/ask")
    @SecurityRequirement(name = "bearer")
    AskResponse ask(@PathVariable String id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AskRequest req) {
        return ask.ask(id, UUID.fromString(jwt.getSubject()), req.question().strip());
    }
}
