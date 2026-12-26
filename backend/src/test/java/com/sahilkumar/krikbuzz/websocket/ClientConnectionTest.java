package com.sahilkumar.krikbuzz.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.websocket.ClientConnection.Offer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class ClientConnectionTest {

    /** Records sends. When stalled it behaves like a phone that has stopped reading. */
    private static class FakeTransport implements Transport {
        final List<String> sent = new ArrayList<>();
        boolean stalled;
        Integer closeCode;
        Consumer<Boolean> pending;

        @Override
        public synchronized void send(String text, Consumer<Boolean> onDone) {
            sent.add(text);
            if (stalled) {
                pending = onDone;
            } else {
                onDone.accept(true); // completes inline, as Tomcat often does
            }
        }

        @Override
        public void ping() {
            sent.add("PING");
        }

        @Override
        public void close(int code, String reason) {
            closeCode = code;
        }
    }

    private final FakeTransport transport = new FakeTransport();

    private ClientConnection at(long seq, int capacity) {
        ClientConnection c = new ClientConnection("demo", transport, capacity);
        c.startAt(seq);
        return c;
    }

    @Test
    void ballsBowledDuringReplayAreBufferedAndFollowInOrder() {
        ClientConnection c = at(105, 64);
        c.offerLiveBall(108, "108");
        c.offerLiveBall(109, "109");
        c.sendReplayed(106, "106");
        c.sendReplayed(107, "107");
        c.sendReplayed(108, "108"); // in the database as well as the buffer
        assertThat(c.tryGoLive()).isTrue();
        c.offerLiveBall(110, "110");
        assertThat(transport.sent).containsExactly("106", "107", "108", "109", "110");
        assertThat(c.getState()).isEqualTo(ConnectionState.LIVE);
    }

    @Test
    void aGapBetweenReplayAndBufferForcesAnotherRead() {
        ClientConnection c = at(105, 64);
        c.offerLiveBall(108, "108");
        c.sendReplayed(106, "106");
        assertThat(c.tryGoLive()).isFalse();
        c.sendReplayed(107, "107");
        c.sendReplayed(108, "108");
        assertThat(c.tryGoLive()).isTrue();
        assertThat(transport.sent).containsExactly("106", "107", "108");
    }

    @Test
    void duplicatesAreDroppedAndALiveGapReturnsToReplay() {
        ClientConnection c = at(10, 64);
        assertThat(c.tryGoLive()).isTrue();
        assertThat(c.offerLiveBall(11, "11")).isEqualTo(Offer.HANDLED);
        assertThat(c.offerLiveBall(11, "11")).isEqualTo(Offer.HANDLED);
        assertThat(c.offerLiveBall(9, "9")).isEqualTo(Offer.HANDLED);
        assertThat(c.offerLiveBall(13, "13")).isEqualTo(Offer.NEEDS_REPLAY);
        assertThat(c.offerLiveBall(14, "14")).isEqualTo(Offer.HANDLED);
        assertThat(c.getState()).isEqualTo(ConnectionState.REPLAYING);
        c.sendReplayed(12, "12");
        assertThat(c.tryGoLive()).isTrue();
        assertThat(transport.sent).containsExactly("11", "12", "13", "14");
    }

    @Test
    void anOverfullReplayBufferFallsBackToTheDatabase() {
        ClientConnection c = at(0, 2048);
        for (long seq = 1; seq <= 300; seq++) {
            c.offerLiveBall(seq, String.valueOf(seq));
        }
        assertThat(c.tryGoLive()).isFalse(); // 256 kept, the rest dropped
        for (long seq = c.lastSentSeq() + 1; seq <= 300; seq++) {
            c.sendReplayed(seq, String.valueOf(seq));
        }
        assertThat(c.tryGoLive()).isTrue();
        assertThat(transport.sent).hasSize(300).doesNotHaveDuplicates().endsWith("300");
    }

    @Test
    void aStalledClientIsDisconnectedOnceItsQueueIsFull() {
        ClientConnection c = at(0, 4);
        c.tryGoLive();
        transport.stalled = true;
        Offer last = Offer.HANDLED;
        for (long seq = 1; seq <= 6; seq++) {
            last = c.offerLiveBall(seq, String.valueOf(seq));
        }
        assertThat(last).isEqualTo(Offer.OVERFLOW); // one in flight, four queued, the sixth does not fit
        assertThat(transport.closeCode).isEqualTo(1013);
        assertThat(c.getState()).isEqualTo(ConnectionState.CLOSED);
        assertThat(transport.sent).hasSize(1);
    }

    @Test
    void onlyOneWriteIsInFlightAndPingsWaitTheirTurn() {
        ClientConnection c = at(0, 16);
        c.tryGoLive();
        transport.stalled = true;
        c.offerLiveBall(1, "1");
        c.ping();
        c.offerLiveBall(2, "2");
        assertThat(transport.sent).containsExactly("1");
        transport.stalled = false;
        transport.pending.accept(true);
        assertThat(transport.sent).containsExactly("1", "PING", "2");
    }

    @Test
    void aLongBacklogCompletingInlineDoesNotRecurse() {
        ClientConnection c = at(0, 200_000);
        c.tryGoLive();
        transport.stalled = true;
        c.offerLiveBall(1, "1");
        for (long seq = 2; seq <= 100_000; seq++) {
            c.offerLiveBall(seq, String.valueOf(seq));
        }
        transport.stalled = false;
        transport.pending.accept(true); // a recursive drain would overflow the stack here
        assertThat(transport.sent).hasSize(100_000);
    }

    @Test
    void replayRacingWithLiveBallsStaysContiguous() throws Exception {
        for (int round = 0; round < 200; round++) {
            FakeTransport t = new FakeTransport();
            ClientConnection c = new ClientConnection("demo", t, 4096);
            c.startAt(0);
            int total = 200;
            AtomicLong persisted = new AtomicLong(50);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                pool.submit(() -> {
                    for (long seq = 51; seq <= total; seq++) {
                        persisted.set(seq); // committed before it is broadcast
                        c.offerLiveBall(seq, String.valueOf(seq));
                    }
                });
                pool.submit(() -> {
                    do {
                        long high = persisted.get();
                        for (long seq = c.lastSentSeq() + 1; seq <= high; seq++) {
                            c.sendReplayed(seq, String.valueOf(seq));
                        }
                    } while (!c.tryGoLive());
                });
                pool.shutdown();
                assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            }
            assertThat(t.sent).hasSize(total);
            for (int i = 0; i < total; i++) {
                assertThat(t.sent.get(i)).isEqualTo(String.valueOf(i + 1));
            }
        }
    }
}
