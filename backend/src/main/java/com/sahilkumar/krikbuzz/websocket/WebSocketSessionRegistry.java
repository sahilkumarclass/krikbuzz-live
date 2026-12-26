package com.sahilkumar.krikbuzz.websocket;

import com.sahilkumar.krikbuzz.ball.service.BallReplayService;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnRole("api")
class WebSocketSessionRegistry {

    /** Rooms are bounded by the number of matches, because the match is validated before a room is created. */
    private final Map<String, MatchRoom> rooms = new ConcurrentHashMap<>();
    private final AtomicInteger active = new AtomicInteger();
    private final BallReplayService replay;

    WebSocketSessionRegistry(BallReplayService replay, MeterRegistry metrics) {
        this.replay = replay;
        Gauge.builder("active_websocket_connections", active, AtomicInteger::get).register(metrics);
    }

    void add(ClientConnection c) {
        rooms.computeIfAbsent(c.getMatchId(), id -> new MatchRoom(id, replay.latestSeq(id))).connections.add(c);
        active.incrementAndGet();
    }

    void remove(ClientConnection c) {
        MatchRoom room = rooms.get(c.getMatchId());
        if (room != null && room.connections.remove(c)) {
            active.decrementAndGet();
        }
    }

    MatchRoom room(String matchId) {
        return rooms.get(matchId);
    }

    Collection<MatchRoom> rooms() {
        return rooms.values();
    }

    int activeCount() {
        return active.get();
    }
}
