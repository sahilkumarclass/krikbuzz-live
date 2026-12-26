package com.sahilkumar.krikbuzz.websocket;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.service.BallReplayService;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Turns whatever Redis delivers (duplicates, gaps, nothing at all) into a gap-free ordered stream per room.
 * PostgreSQL decides what was bowled; Redis only makes it fast.
 */
@Slf4j
@Service
@ConditionalOnRole("api")
class MatchBroadcastService {

    private static final long REPLAY_STALL_MS = 10_000;

    private final WebSocketSessionRegistry registry;
    private final BallReplayService replay;
    private final ObjectMapper mapper;
    private final AppProperties.Websocket config;
    private final Clock clock;
    private final Counter sent;
    private final Counter replayed;
    private final Counter overflows;
    private final Counter recovered;
    private final Timer latency;
    /** Bounds how many fans read history at once, which protects the database during a reconnect storm. */
    private final ThreadPoolExecutor replayPool;

    MatchBroadcastService(WebSocketSessionRegistry registry, BallReplayService replay, ObjectMapper mapper,
                          AppProperties props, Clock clock, MeterRegistry metrics) {
        this.registry = registry;
        this.replay = replay;
        this.mapper = mapper;
        this.config = props.websocket();
        this.clock = clock;
        this.sent = metrics.counter("websocket_messages_sent");
        this.replayed = metrics.counter("websocket_replay_balls");
        this.overflows = metrics.counter("websocket_queue_overflows");
        this.recovered = metrics.counter("websocket_reconciled_balls");
        this.latency = Timer.builder("ball_broadcast_latency").description("Ball creation to hand-off to the sockets")
                .publishPercentileHistogram().register(metrics);
        this.replayPool = new ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(config.maxConnections()), r -> new Thread(r, "ws-replay"));
        this.replayPool.allowCoreThreadTimeOut(true);
    }

    // ---- live path -------------------------------------------------------------------------------------------------

    /** Called for each ball from Redis, on the single subscriber thread. */
    void onBall(String matchId, long seq, String json) {
        MatchRoom room = registry.room(matchId);
        if (room == null) {
            return;
        }
        synchronized (room) {
            if (seq <= room.lastBroadcastSeq) {
                return; // outbox re-send, or the reconciler got there first
            }
            if (seq > room.lastBroadcastSeq + 1) {
                catchUp(room, seq - 1);
            }
            broadcastBall(room, seq, json);
        }
    }

    void onEvent(String matchId, String json) {
        MatchRoom room = registry.room(matchId);
        if (room != null) {
            room.connections.forEach(c -> {
                if (c.sendEvent(json)) {
                    sent.increment();
                } else {
                    overflows.increment();
                }
            });
        }
    }

    /**
     * Compares each room with PostgreSQL. While Redis works this finds nothing to do; when Redis is down, or its
     * subscription silently drops a message, balls still arrive within one reconcile interval.
     */
    @Scheduled(fixedDelayString = "${krikbuzz.websocket.reconcile-ms}")
    void reconcile() {
        for (MatchRoom room : registry.rooms()) {
            if (room.connections.isEmpty()) {
                continue;
            }
            try {
                long persisted = replay.latestSeq(room.matchId);
                synchronized (room) {
                    if (persisted > room.lastBroadcastSeq) {
                        catchUp(room, persisted);
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Reconcile failed matchId={}: {}", room.matchId, e.getMessage());
            }
        }
    }

    /** Reads balls missing from the live stream. Caller holds the room lock. */
    private void catchUp(MatchRoom room, long upTo) {
        if (room.connections.isEmpty()) {
            room.lastBroadcastSeq = upTo; // nobody to tell; anyone joining later replays from PostgreSQL
            return;
        }
        while (room.lastBroadcastSeq < upTo) {
            List<BallEvent> page = replay.page(room.matchId, room.lastBroadcastSeq, upTo);
            if (page.isEmpty()) {
                return;
            }
            page.forEach(b -> broadcastBall(room, b.seq(), toJson(b)));
            recovered.increment(page.size());
        }
    }

    private void broadcastBall(MatchRoom room, long seq, String json) {
        room.lastBroadcastSeq = seq;
        for (ClientConnection c : room.connections) {
            switch (c.offerLiveBall(seq, json)) {
                case HANDLED -> sent.increment();
                case OVERFLOW -> overflows.increment();
                case NEEDS_REPLAY -> startReplay(c);
            }
        }
    }

    void recordLatency(Instant ballCreatedAt) {
        latency.record(Duration.between(ballCreatedAt, clock.instant()));
    }

    // ---- replay ----------------------------------------------------------------------------------------------------

    void startReplay(ClientConnection c) {
        try {
            replayPool.execute(() -> replayUntilLive(c));
        } catch (RejectedExecutionException e) {
            c.close(1013, "server busy");
        }
    }

    /**
     * The connection is already registered, so every ball bowled from now on is either in PostgreSQL by the time the
     * high-water mark is read or lands in the connection's buffer. The two overlap; they never leave a gap.
     */
    private void replayUntilLive(ClientConnection c) {
        try {
            do {
                long highWater = replay.latestSeq(c.getMatchId());
                while (c.lastSentSeq() < highWater && c.getState() != ConnectionState.CLOSED) {
                    List<BallEvent> page = replay.page(c.getMatchId(), c.lastSentSeq(), highWater);
                    if (page.isEmpty()) {
                        break;
                    }
                    for (BallEvent ball : page) {
                        if (!c.awaitRoom(REPLAY_STALL_MS)) {
                            overflows.increment();
                            c.close(1013, "client too slow");
                            return;
                        }
                        if (!c.sendReplayed(ball.seq(), toJson(ball))) {
                            return;
                        }
                    }
                    replayed.increment(page.size());
                }
            } while (!c.tryGoLive());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            c.close(1001, "server shutting down");
        } catch (RuntimeException e) {
            log.warn("Replay failed matchId={}: {}", c.getMatchId(), e.getMessage());
            c.close(1011, "replay failed");
        }
    }

    // ---- liveness --------------------------------------------------------------------------------------------------

    /** The JSON heartbeat lets browsers notice a dead link; the protocol ping lets the server notice a dead fan. */
    @Scheduled(fixedDelayString = "${krikbuzz.websocket.heartbeat-ms}")
    void heartbeat() {
        for (MatchRoom room : registry.rooms()) {
            long latest;
            synchronized (room) {
                latest = room.lastBroadcastSeq;
            }
            String json = "{\"type\":\"heartbeat\",\"matchId\":\"" + room.matchId + "\",\"latestSeq\":" + latest
                    + ",\"serverTime\":\"" + clock.instant() + "\"}";
            for (ClientConnection c : room.connections) {
                if (c.silentFor(config.heartbeatMs() * 3)) {
                    c.close(1001, "idle timeout");
                } else {
                    c.sendEvent(json);
                    c.ping();
                }
            }
        }
    }

    @PreDestroy
    void shutdown() {
        registry.rooms().forEach(r -> r.connections.forEach(c -> c.close(1012, "server restarting")));
        replayPool.shutdownNow();
    }

    private String toJson(BallEvent ball) {
        try {
            return mapper.writeValueAsString(ball);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
