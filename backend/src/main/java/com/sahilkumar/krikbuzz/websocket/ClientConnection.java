package com.sahilkumar.krikbuzz.websocket;

import java.util.Map;
import java.util.TreeMap;
import lombok.Getter;

/**
 * One fan's connection and its position in the ball stream. {@code lastSentSeq} only ever moves forward by one, which is
 * what makes duplicates, gaps and reordering impossible on a single connection.
 */
class ClientConnection {

    /** Outcome of offering a live ball. */
    enum Offer { HANDLED, NEEDS_REPLAY, OVERFLOW }

    private static final int MAX_BUFFER = 256;

    @Getter
    private final String matchId;
    private final Transport transport;
    private final OutboundMessageQueue queue;
    /** Live balls that arrived during replay, by sequence. */
    private final TreeMap<Long, String> buffer = new TreeMap<>();
    private boolean bufferDropped;
    private long lastSentSeq;
    @Getter
    private volatile ConnectionState state = ConnectionState.REPLAYING;
    private volatile long lastPongNanos = System.nanoTime();

    ClientConnection(String matchId, Transport transport, int queueCapacity) {
        this.matchId = matchId;
        this.transport = transport;
        this.queue = new OutboundMessageQueue(queueCapacity, transport, () -> close(1011, "send failed"));
    }

    synchronized void startAt(long seq) {
        lastSentSeq = seq;
    }

    synchronized long lastSentSeq() {
        return lastSentSeq;
    }

    synchronized Offer offerLiveBall(long seq, String json) {
        if (state == ConnectionState.CLOSED || seq <= lastSentSeq) {
            return Offer.HANDLED;
        }
        if (state == ConnectionState.LIVE && seq == lastSentSeq + 1) {
            return sendBall(seq, json) ? Offer.HANDLED : Offer.OVERFLOW;
        }
        if (buffer.size() < MAX_BUFFER) {
            buffer.put(seq, json);
        } else {
            bufferDropped = true; // still in PostgreSQL; the replay loop reads it from there
        }
        if (state == ConnectionState.LIVE) {
            state = ConnectionState.REPLAYING;
            return Offer.NEEDS_REPLAY;
        }
        return Offer.HANDLED;
    }

    /** Called only by the replay task, in ascending order. */
    synchronized boolean sendReplayed(long seq, String json) {
        return seq <= lastSentSeq || sendBall(seq, json);
    }

    /**
     * Drains the buffer and switches to LIVE in one step, so no ball can slip in between.
     *
     * @return false if the buffer does not continue from what was replayed and PostgreSQL must be read again
     */
    synchronized boolean tryGoLive() {
        if (state == ConnectionState.CLOSED) {
            return true;
        }
        buffer.headMap(lastSentSeq, true).clear();
        while (!buffer.isEmpty() && buffer.firstKey() == lastSentSeq + 1) {
            Map.Entry<Long, String> next = buffer.pollFirstEntry();
            if (!sendBall(next.getKey(), next.getValue())) {
                return true; // closed as a slow client
            }
        }
        if (!buffer.isEmpty() || bufferDropped) {
            buffer.clear();
            bufferDropped = false;
            return false;
        }
        state = ConnectionState.LIVE;
        return true;
    }

    private boolean sendBall(long seq, String json) {
        if (!queue.offer(json)) {
            close(1013, "client too slow");
            return false;
        }
        lastSentSeq = seq;
        return true;
    }

    /** Events other than balls: ordered with the stream, but they never move the sequence. */
    boolean sendEvent(String json) {
        if (state != ConnectionState.CLOSED && !queue.offer(json)) {
            close(1013, "client too slow");
            return false;
        }
        return true;
    }

    boolean awaitRoom(long timeoutMs) throws InterruptedException {
        return queue.awaitRoom(timeoutMs);
    }

    void ping() {
        queue.offerPing();
    }

    void onPong() {
        lastPongNanos = System.nanoTime();
    }

    boolean silentFor(long ms) {
        return System.nanoTime() - lastPongNanos > ms * 1_000_000;
    }

    void close(int code, String reason) {
        if (markClosed()) {
            transport.close(code, reason);
        }
    }

    synchronized boolean markClosed() {
        if (state == ConnectionState.CLOSED) {
            return false;
        }
        state = ConnectionState.CLOSED;
        buffer.clear();
        queue.stop();
        return true;
    }
}
