package com.sahilkumar.krikbuzz.websocket;

import com.sahilkumar.krikbuzz.ball.service.BallReplayService;
import com.sahilkumar.krikbuzz.common.ApiException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

/** {@code /ws?matchId=demo&since=100}. The feed is one-way: messages from clients are ignored. */
@Slf4j
@Component
@ConditionalOnRole("api")
class MatchWebSocketHandler extends TextWebSocketHandler {

    /** Application close codes; clients should not retry these. */
    static final CloseStatus BAD_REQUEST = new CloseStatus(4400, "invalid since");
    static final CloseStatus MATCH_NOT_FOUND = new CloseStatus(4404, "match not found");

    private final WebSocketSessionRegistry registry;
    private final MatchBroadcastService broadcast;
    private final BallReplayService replay;
    private final AppProperties.Websocket config;
    private final Counter reconnections;
    private final Map<String, ClientConnection> bySession = new ConcurrentHashMap<>();

    MatchWebSocketHandler(WebSocketSessionRegistry registry, MatchBroadcastService broadcast, BallReplayService replay,
                          AppProperties props, MeterRegistry metrics) {
        this.registry = registry;
        this.broadcast = broadcast;
        this.replay = replay;
        this.config = props.websocket();
        this.reconnections = Counter.builder("websocket_reconnections")
                .description("Connections that asked to resume from a sequence").register(metrics);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        Map<String, String> query = UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().toSingleValueMap();
        String matchId = query.get("matchId");
        Long since;
        long latest;
        try {
            since = BallReplayService.parseSince(query.get("since"));
        } catch (ApiException e) {
            session.close(BAD_REQUEST);
            return;
        }
        try {
            latest = replay.latestSeq(matchId == null ? "" : matchId);
        } catch (ApiException e) {
            session.close(MATCH_NOT_FOUND);
            return;
        }
        if (registry.activeCount() >= config.maxConnections()) {
            session.close(CloseStatus.SERVICE_OVERLOAD);
            return;
        }

        ClientConnection c = new ClientConnection(matchId, new TomcatTransport(session, config.sendTimeoutMs()),
                config.queueCapacity());
        // Without 'since' the feed starts now. A 'since' beyond the stream (the database was reset) is clamped too.
        long start = since == null ? latest : Math.min(since, latest);
        c.startAt(start);
        bySession.put(session.getId(), c);
        registry.add(c); // must precede the replay read: see MatchBroadcastService#replayUntilLive
        if (since != null) {
            reconnections.increment();
        }
        c.sendEvent("{\"type\":\"connected\",\"matchId\":\"" + matchId + "\",\"since\":" + start
                + ",\"latestSeq\":" + latest + "}");
        broadcast.startReplay(c);
        log.debug("ws connected matchId={} since={} latest={}", matchId, start, latest);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // One-way feed.
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        ClientConnection c = bySession.get(session.getId());
        if (c != null) {
            c.onPong();
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) {
        log.debug("ws transport error: {}", error.toString());
        cleanUp(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanUp(session);
    }

    private void cleanUp(WebSocketSession session) {
        ClientConnection c = bySession.remove(session.getId());
        if (c != null) {
            c.markClosed();
            registry.remove(c);
        }
    }
}
