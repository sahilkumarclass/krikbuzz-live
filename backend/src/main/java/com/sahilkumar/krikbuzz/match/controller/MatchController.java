package com.sahilkumar.krikbuzz.match.controller;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService;
import com.sahilkumar.krikbuzz.ball.service.BallDeliveryService.Trigger;
import com.sahilkumar.krikbuzz.ball.service.BallReplayService;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.MatchSnapshot;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics;
import com.sahilkumar.krikbuzz.match.dto.MatchSummary;
import com.sahilkumar.krikbuzz.match.service.MatchQueryService;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@Profile("simulator-test")
@RestController
@RequestMapping("/api/matches")
@RequiredArgsConstructor
public class MatchController {

    private final MatchQueryService matches;
    private final BallReplayService replay;
    private final BallDeliveryService deliveries;
    private final ObjectMapper mapper;

    @GetMapping
    List<MatchSummary> list() {
        return matches.list();
    }

    @GetMapping("/{id}")
    MatchSnapshot get(@PathVariable String id) {
        return matches.snapshot(id);
    }

    @GetMapping("/{id}/scorecard")
    Map<String, List<InningsCard>> scorecard(@PathVariable String id) {
        return Map.of("innings", matches.scorecard(id));
    }

    @GetMapping("/{id}/statistics")
    MatchStatistics statistics(@PathVariable String id) {
        return matches.statistics(id);
    }

    @Operation(summary = "Every persisted ball with seq > since, ascending and never truncated")
    @GetMapping(value = "/{id}/balls", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StreamingResponseBody> balls(@PathVariable String id, @RequestParam(required = false) String since) {
        Long parsed = BallReplayService.parseSince(since);
        long from = parsed == null ? 0 : parsed;
        long upTo = replay.latestSeq(id);
        // Pages are written as they are read, so a long history costs neither memory nor a long transaction.
        StreamingResponseBody body = out -> {
            try (JsonGenerator json = mapper.createGenerator(out)) {
                json.writeStartObject();
                json.writeArrayFieldStart("balls");
                long cursor = from;
                while (cursor < upTo) {
                    List<BallEvent> page = replay.page(id, cursor, upTo);
                    if (page.isEmpty()) {
                        break;
                    }
                    for (BallEvent ball : page) {
                        json.writePOJO(ball);
                    }
                    cursor = page.getLast().seq();
                }
                json.writeEndArray();
                json.writeEndObject();
            }
        };
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @Operation(summary = "Bowl one ball now (ADMIN)")
    @SecurityRequirement(name = "bearer")
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/simulate")
    BallEvent simulate(@PathVariable String id) {
        return deliveries.deliver(id, Trigger.ADMIN).ball();
    }
}
