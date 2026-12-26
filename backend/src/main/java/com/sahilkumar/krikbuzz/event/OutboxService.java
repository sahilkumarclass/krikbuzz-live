package com.sahilkumar.krikbuzz.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes events in the caller's transaction; {@link OutboxPublisher} sends them once it commits. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OutboxService {

    /** Raised so a publisher in this process can dispatch right after commit. */
    public record OutboxWritten() {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher events;

    /** @param key unique per logical event, so writing it twice is a no-op */
    public void enqueue(String matchId, EventType type, String key, Object payload) {
        int inserted = jdbc.sql("""
                        insert into outbox_events (aggregate_id, event_type, event_key, payload)
                        values (?, ?, ?, ?) on conflict (event_key) do nothing""")
                .params(List.of(matchId, type.name(), type.wireName + ":" + key, toJson(payload))).update();
        if (inserted > 0) {
            events.publishEvent(new OutboxWritten());
        }
    }

    /** Builds a non-ball event body. These never carry a top-level {@code seq}. */
    public static Map<String, Object> body(EventType type, String matchId, Object... keyValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type.wireName);
        body.put("matchId", matchId);
        for (int i = 0; i < keyValues.length; i += 2) {
            body.put((String) keyValues[i], keyValues[i + 1]);
        }
        return body;
    }

    private String toJson(Object payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
