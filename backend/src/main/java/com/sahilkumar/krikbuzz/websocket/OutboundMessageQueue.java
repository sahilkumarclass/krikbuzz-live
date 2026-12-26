package com.sahilkumar.krikbuzz.websocket;

import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded, strictly ordered send queue for one connection. At most one write is in flight. The work-in-progress counter
 * makes {@link #pump} safe to call from any thread and keeps completions that arrive inline from recursing.
 */
class OutboundMessageQueue {

    /** Queued like a message so a ping never overlaps a write. */
    private static final String PING = new String("ping");

    private final Queue<String> queue;
    private final int capacity;
    private final Transport transport;
    private final Runnable onFailure;
    private final AtomicInteger wip = new AtomicInteger();
    private volatile boolean inFlight;
    private volatile boolean stopped;

    OutboundMessageQueue(int capacity, Transport transport, Runnable onFailure) {
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.capacity = capacity;
        this.transport = transport;
        this.onFailure = onFailure;
    }

    /** @return false when full: the client is not keeping up */
    boolean offer(String message) {
        if (stopped) {
            return true;
        }
        if (!queue.offer(message)) {
            return false;
        }
        pump();
        return true;
    }

    void offerPing() {
        offer(PING);
    }

    /** Lets replay pause instead of overrunning a slow client. */
    boolean awaitRoom(long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMs * 1_000_000;
        synchronized (this) {
            while (!stopped && queue.size() > capacity / 2) {
                long left = (deadline - System.nanoTime()) / 1_000_000;
                if (left <= 0) {
                    return false;
                }
                wait(left);
            }
        }
        return true;
    }

    void stop() {
        stopped = true;
        queue.clear();
        synchronized (this) {
            notifyAll();
        }
    }

    private void pump() {
        if (wip.getAndIncrement() != 0) {
            return;
        }
        int missed = 1;
        do {
            while (!inFlight && !stopped) {
                String next = queue.poll();
                if (next == null) {
                    break;
                }
                if (next == PING) {
                    transport.ping();
                    continue;
                }
                inFlight = true;
                transport.send(next, this::completed);
            }
            missed = wip.addAndGet(-missed);
        } while (missed != 0);
    }

    private void completed(boolean ok) {
        if (!ok) {
            stop();
            onFailure.run();
            return;
        }
        inFlight = false;
        if (queue.size() <= capacity / 2) {
            synchronized (this) {
                notifyAll();
            }
        }
        pump();
    }
}
