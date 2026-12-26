package com.sahilkumar.krikbuzz.websocket;

import java.util.function.Consumer;

/** The socket operations the queue needs, separated so that queue and replay logic can be tested without a network. */
public interface Transport {

    /** Starts a non-blocking send and reports completion exactly once, possibly before returning. */
    void send(String text, Consumer<Boolean> onDone);

    void ping();

    void close(int code, String reason);
}
