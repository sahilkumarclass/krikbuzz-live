package com.sahilkumar.krikbuzz.notification;

import com.sahilkumar.krikbuzz.common.ApiException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.match.service.MatchQueryService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Profile("simulator-test")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    /** Shape of the browser's PushSubscription.toJSON(), plus the match to follow. */
    public record SubscribeRequest(@NotBlank String matchId, @NotBlank @Size(max = 1000) String endpoint,
                                   @NotNull @Valid Keys keys) {
        public record Keys(@NotBlank @Size(max = 200) String p256dh, @NotBlank @Size(max = 100) String auth) {
        }
    }

    public record UnsubscribeRequest(@NotBlank @Size(max = 1000) String endpoint) {
    }

    static class UnsupportedPushEndpointException extends ApiException {
        UnsupportedPushEndpointException() {
            super(HttpStatus.BAD_REQUEST, "UNSUPPORTED_PUSH_ENDPOINT", "This push service is not supported.");
        }
    }

    static class PushDisabledException extends ApiException {
        PushDisabledException() {
            super(HttpStatus.SERVICE_UNAVAILABLE, "PUSH_DISABLED", "Wicket alerts are not set up on this server.");
        }
    }

    private final PushSubscriptionStore subscriptions;
    private final MatchQueryService matches;
    private final AppProperties props;

    @GetMapping("/config")
    Map<String, Object> config() {
        return props.vapid().configured() ? Map.of("enabled", true, "publicKey", props.vapid().publicKey())
                : Map.of("enabled", false);
    }

    @PostMapping("/subscribe")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearer")
    Map<String, Boolean> subscribe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SubscribeRequest req) {
        if (!props.vapid().configured()) {
            throw new PushDisabledException();
        }
        if (!PushEndpoints.isAllowed(req.endpoint())) {
            throw new UnsupportedPushEndpointException();
        }
        matches.require(req.matchId());
        subscriptions.save(UUID.fromString(jwt.getSubject()), req.matchId(), req.endpoint(), req.keys().p256dh(), req.keys().auth());
        return Map.of("subscribed", true);
    }

    @DeleteMapping("/unsubscribe")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearer")
    void unsubscribe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UnsubscribeRequest req) {
        subscriptions.delete(UUID.fromString(jwt.getSubject()), req.endpoint());
    }
}
