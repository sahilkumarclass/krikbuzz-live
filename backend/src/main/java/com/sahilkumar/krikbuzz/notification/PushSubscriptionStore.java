package com.sahilkumar.krikbuzz.notification;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PushSubscriptionStore {

    public record Subscription(long id, String endpoint, String p256dh, String auth) {
    }

    private final JdbcClient jdbc;

    /** A browser keeps one endpoint; subscribing again from it refreshes the keys and owner. */
    public void save(UUID userId, String matchId, String endpoint, String p256dh, String auth) {
        jdbc.sql("""
                insert into push_subscriptions (user_id, match_id, endpoint, p256dh, auth) values (?, ?, ?, ?, ?)
                on conflict (endpoint) do update set user_id = excluded.user_id, match_id = excluded.match_id,
                  p256dh = excluded.p256dh, auth = excluded.auth""")
                .params(userId, matchId, endpoint, p256dh, auth).update();
    }

    public void delete(UUID userId, String endpoint) {
        jdbc.sql("delete from push_subscriptions where user_id = ? and endpoint = ?").params(userId, endpoint).update();
    }

    public void deleteExpired(long id) {
        jdbc.sql("delete from push_subscriptions where id = ?").param(id).update();
    }

    public List<Subscription> page(String matchId, long afterId, int limit) {
        return jdbc.sql("select id, endpoint, p256dh, auth from push_subscriptions where match_id = ? and id > ? order by id limit ?")
                .params(matchId, afterId, limit).query(Subscription.class).list();
    }

    /** @return false if this wicket was already claimed for this subscription */
    public boolean claim(long subscriptionId, long ballSeq) {
        return jdbc.sql("insert into push_deliveries (subscription_id, ball_seq) values (?, ?) on conflict do nothing")
                .params(subscriptionId, ballSeq).update() == 1;
    }
}
