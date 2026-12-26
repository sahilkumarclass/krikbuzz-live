package com.sahilkumar.krikbuzz.feed;

import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reservations commit before HTTP, so errors and restarts cannot silently reset the allowance. */
@Repository
@Profile("!simulator-test")
@RequiredArgsConstructor
class CricketStore {
    record Cached(String payload, Instant at) {}
    private final JdbcClient jdbc;

    Optional<Cached> read(String key) {
        return jdbc.sql("select payload, fetched_at from cricket_cache where cache_key = ?")
                .param(key).query((r, n) -> new Cached(r.getString(1), r.getTimestamp(2).toInstant())).optional();
    }

    @Transactional
    public void reserve(String key, int cost) {
        int available = jdbc.sql("""
                select case when reported_on = (now() at time zone 'UTC')::date
                    then remaining else 100 end from cricket_budget where id=1 for update
                """).query(Integer.class).single();
        jdbc.sql("delete from cricket_requests where requested_at <= now() - interval '24 hours'").update();
        int total = jdbc.sql("select coalesce(sum(cost), 0) from cricket_requests").query(Integer.class).single();
        int details = jdbc.sql("select coalesce(sum(cost), 0) from cricket_requests where cache_key <> 'scores'")
                .query(Integer.class).single();
        // Leave at least 72 of the 100 daily hits for the shared score feed.
        if (total + cost > 100 || available < cost || (!key.equals("scores") && details + cost > 28)) {
            throw new RateLimitException("CRICKET_QUOTA", "Daily CricketData allowance reached. Try again later.", 1200);
        }
        boolean recent = jdbc.sql("""
                select exists(select 1 from cricket_requests where cache_key = ?
                    and requested_at > now() - interval '2 minutes')
                """).param(key).query(Boolean.class).single();
        if (recent) {
            throw new RateLimitException("CRICKET_COOLDOWN", "CricketData is updating. Try again in two minutes.", 120);
        }
        jdbc.sql("insert into cricket_requests(cache_key, cost) values (?, ?)").params(key, cost).update();
        jdbc.sql("update cricket_budget set remaining = ?, reported_on = (now() at time zone 'UTC')::date where id=1")
                .param(available - cost).update();
    }

    @Transactional
    public void save(String key, Cached entry, List<Fixture> games, CricketDataClient.Response response) {
        jdbc.sql("""
                insert into cricket_cache(cache_key, payload, fetched_at) values (?, ?, ?)
                on conflict (cache_key) do update set payload=excluded.payload, fetched_at=excluded.fetched_at
                """).params(key, entry.payload(), Timestamp.from(entry.at())).update();
        jdbc.sql("update cricket_budget set remaining = least(remaining, ?) where id=1")
                .param(Math.max(0, response.limit() - response.used())).update();
        if (key.equals("scores")) {
            for (Fixture fixture : games) {
                jdbc.sql("insert into match_channels(id, source) values (?, 'cricketdata') on conflict do nothing")
                        .param(fixture.id()).update();
            }
            jdbc.sql("delete from cricket_cache where fetched_at < now() - interval '30 days'").update();
        }
    }
}
