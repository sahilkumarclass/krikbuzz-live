package com.sahilkumar.krikbuzz.websocket;

import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.standard.StandardWebSocketSession;

/**
 * Uses the container's asynchronous writes. Fan-out then costs no thread per connection, and one stalled phone cannot
 * hold up the thread that is broadcasting to everybody else.
 */
@Slf4j
class TomcatTransport implements Transport {

    private final Session session;

    TomcatTransport(WebSocketSession spring, long sendTimeoutMs) {
        this.session = ((StandardWebSocketSession) spring).getNativeSession();
        this.session.getAsyncRemote().setSendTimeout(sendTimeoutMs);
        this.session.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", sendTimeoutMs);
    }

    @Override
    public void send(String text, Consumer<Boolean> onDone) {
        try {
            session.getAsyncRemote().sendText(text, result -> onDone.accept(result.isOK()));
        } catch (RuntimeException e) { // session closed between the check and the write
            onDone.accept(false);
        }
    }

    @Override
    public void ping() {
        try {
            session.getAsyncRemote().sendPing(ByteBuffer.allocate(0));
        } catch (IOException | RuntimeException e) {
            close(1011, "ping failed");
        }
    }

    @Override
    public void close(int code, String reason) {
        try {
            session.close(new CloseReason(CloseReason.CloseCodes.getCloseCode(code), reason));
        } catch (IOException | RuntimeException e) {
            log.debug("Close failed: {}", e.getMessage());
        }
    }
}
