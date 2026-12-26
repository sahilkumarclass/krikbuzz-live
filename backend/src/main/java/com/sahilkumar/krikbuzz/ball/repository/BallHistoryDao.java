package com.sahilkumar.krikbuzz.ball.repository;

import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Keyset reads over the (match_id, seq) index. */
@Repository
@RequiredArgsConstructor
public class BallHistoryDao {

    private static final String SELECT = """
            select b.*, i.innings_number, i.batting_team_id, i.target, m.max_overs
            from balls b join innings i on i.id = b.innings_id join matches m on m.id = b.match_id
            """;

    private final JdbcClient jdbc;

    /** Balls with {@code after < seq <= upTo}, ascending, at most {@code limit}. */
    public List<BallRow> page(String matchId, long after, long upTo, int limit) {
        return jdbc.sql(SELECT + " where b.match_id = ? and b.seq > ? and b.seq <= ? order by b.seq limit ?")
                .params(matchId, after, upTo, limit).query(BallHistoryDao::map).list();
    }

    /** The latest balls of one cycle, newest first. */
    public List<BallRow> latest(long cycleId, String matchId, int limit) {
        return jdbc.sql(SELECT + " where b.match_id = ? and b.cycle_id = ? order by b.seq desc limit ?")
                .params(matchId, cycleId, limit).query(BallHistoryDao::map).list();
    }

    private static BallRow map(ResultSet r, int n) throws SQLException {
        return new BallRow(r.getString("match_id"), r.getLong("seq"), r.getLong("cycle_id"),
                r.getInt("innings_number"), r.getString("batting_team_id"), r.getObject("target", Integer.class),
                r.getInt("max_overs"), r.getInt("over_number"), r.getInt("delivery_number"),
                r.getString("batsman_id"), r.getString("non_striker_id"), r.getString("bowler_id"),
                r.getInt("bat_runs"), r.getInt("extra_runs"), r.getString("extra_type"), r.getInt("total_runs"),
                r.getBoolean("is_legal"), r.getBoolean("is_wicket"), r.getString("wicket_type"),
                r.getString("dismissed_player_id"), r.getInt("score_after"), r.getInt("wickets_after"),
                r.getInt("legal_balls_after"), r.getString("next_striker_id"), r.getString("next_non_striker_id"),
                r.getString("next_bowler_id"), r.getBoolean("innings_completed"), r.getBoolean("match_completed"),
                r.getString("commentary"), r.getTimestamp("created_at").toInstant());
    }
}
