package com.sahilkumar.krikbuzz.chat.service;

import com.sahilkumar.krikbuzz.chat.dto.ChatMessageResponse;
import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.OutboxService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class ChatStore {

    private final JdbcClient jdbc;
    private final OutboxService outbox;
    private final Clock clock;

    /** The message and its broadcast commit together. Only approved messages ever reach this method. */
    @Transactional
    public ChatMessageResponse saveApproved(String matchId, UUID userId, String userName, String text) {
        Instant now = clock.instant();
        long id = jdbc.sql("""
                insert into chat_messages (match_id, user_id, text, moderation_status, created_at)
                values (?, ?, ?, 'APPROVED', ?) returning id""")
                .params(matchId, userId, text, Timestamp.from(now)).query(Long.class).single();
        ChatMessageResponse message = new ChatMessageResponse("chat", matchId, id, userId.toString(), userName, text, now);
        outbox.enqueue(matchId, EventType.CHAT, matchId + ":" + id, message);
        return message;
    }

    /** The {@code limit} messages before {@code before}, returned oldest first for display. */
    @Transactional(readOnly = true)
    public List<ChatMessageResponse> page(String matchId, long before, int limit) {
        return jdbc.sql("""
                select c.id, c.user_id, u.name, c.text, c.created_at from chat_messages c join users u on u.id = c.user_id
                where c.match_id = ? and c.id < ? order by c.id desc limit ?""")
                .params(matchId, before, limit)
                .query((r, n) -> new ChatMessageResponse("chat", matchId, r.getLong("id"), r.getString("user_id"),
                        r.getString("name"), r.getString("text"), r.getTimestamp("created_at").toInstant()))
                .list().reversed();
    }
}
