package com.sahilkumar.krikbuzz.leaderboard;

import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.DefaultTypedTuple;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * PostgreSQL holds the points; a Redis sorted set holds the order. The set stores absolute scores, expires, and is
 * rebuilt when missing, so it can be stale for a moment but never wrong for long. Order: points, then correct
 * predictions, then user id (descending in both stores), which makes ranks unique and stable.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaderboardService {

    public static final int BROADCAST_SIZE = 20;
    private static final int PAGE_SIZE = 50;
    private static final Duration TTL = Duration.ofMinutes(10);
    /** Room for up to a million correct predictions per fan inside a double's 53 exact bits. */
    private static final double POINTS_FACTOR = 1_000_000d;
    private static final String COLUMNS = """
            l.user_id::text as user_id, u.name, l.total_points as points, l.correct_predictions, l.near_predictions, l.total_predictions
            from leaderboard l join users u on u.id = l.user_id where l.match_id = :match
            """;

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final MatchRepository matches;

    public List<LeaderboardEntry> top(String matchId) {
        if (!matches.existsById(matchId)) {
            throw new MatchNotFoundException(matchId);
        }
        try {
            Set<String> ids = redis.opsForZSet().reverseRange(key(matchId), 0, PAGE_SIZE - 1);
            if (ids == null || ids.isEmpty()) {
                refreshCache(matchId);
                return topFromDatabase(matchId, PAGE_SIZE);
            }
            return hydrate(matchId, new ArrayList<>(ids));
        } catch (DataAccessException e) {
            log.warn("Leaderboard cache unavailable, reading PostgreSQL: {}", e.getMessage());
            return topFromDatabase(matchId, PAGE_SIZE);
        }
    }

    public List<LeaderboardEntry> topFromDatabase(String matchId, int limit) {
        return jdbc.sql("select row_number() over (order by l.total_points desc, l.correct_predictions desc, l.user_id desc) as rank, "
                        + COLUMNS + " order by rank limit :limit")
                .param("match", matchId).param("limit", limit).query(LeaderboardEntry.class).list();
    }

    public Optional<LeaderboardEntry> standing(String matchId, UUID userId) {
        return jdbc.sql("""
                select (select count(*) + 1 from leaderboard o where o.match_id = l.match_id
                         and (o.total_points, o.correct_predictions, o.user_id) > (l.total_points, l.correct_predictions, l.user_id)) as rank,
                """ + COLUMNS + " and l.user_id = :user")
                .param("match", matchId).param("user", userId).query(LeaderboardEntry.class).optional();
    }

    /** Replaces the sorted set from PostgreSQL. Safe to call any number of times. */
    public void refreshCache(String matchId) {
        try {
            Set<TypedTuple<String>> tuples = jdbc.sql("""
                    select user_id::text as id, total_points, correct_predictions from leaderboard
                    where match_id = ? order by total_points desc, correct_predictions desc, user_id desc limit 10000""")
                    .param(matchId)
                    .query((r, n) -> (TypedTuple<String>) new DefaultTypedTuple<>(r.getString("id"),
                            r.getInt("total_points") * POINTS_FACTOR + r.getInt("correct_predictions")))
                    .set();
            if (!tuples.isEmpty()) {
                redis.opsForZSet().add(key(matchId), tuples);
                redis.expire(key(matchId), TTL);
            }
        } catch (DataAccessException e) {
            log.warn("Leaderboard cache refresh failed: {}", e.getMessage());
        }
    }

    private List<LeaderboardEntry> hydrate(String matchId, List<String> ids) {
        Map<String, LeaderboardEntry> byId = jdbc.sql("select 0 as rank, " + COLUMNS + " and l.user_id in (:ids)")
                .param("match", matchId).param("ids", ids.stream().map(UUID::fromString).toList())
                .query(LeaderboardEntry.class).list().stream()
                .collect(Collectors.toMap(LeaderboardEntry::userId, Function.identity()));
        List<LeaderboardEntry> result = new ArrayList<>();
        for (String id : ids) {
            LeaderboardEntry e = byId.get(id);
            if (e != null) {
                result.add(new LeaderboardEntry(result.size() + 1, e.userId(), e.name(), e.points(),
                        e.correctPredictions(), e.nearPredictions(), e.totalPredictions()));
            }
        }
        return result;
    }

    private static String key(String matchId) {
        return "leaderboard:" + matchId;
    }
}
