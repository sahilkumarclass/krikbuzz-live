package com.sahilkumar.krikbuzz.prediction.service;

import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import com.sahilkumar.krikbuzz.innings.repository.InningsRepository;
import com.sahilkumar.krikbuzz.leaderboard.LeaderboardService;
import com.sahilkumar.krikbuzz.match.entity.Match;
import com.sahilkumar.krikbuzz.match.entity.MatchStatus;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import com.sahilkumar.krikbuzz.prediction.Bucket;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.DuplicatePredictionException;
import com.sahilkumar.krikbuzz.prediction.PredictionExceptions.InvalidPredictionBucketException;
import com.sahilkumar.krikbuzz.prediction.dto.MyPredictions;
import com.sahilkumar.krikbuzz.prediction.dto.PredictionRequest;
import com.sahilkumar.krikbuzz.prediction.dto.PredictionResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PredictionService {

    private static final int HISTORY = 50;

    private final MatchRepository matches;
    private final InningsRepository inningsRepository;
    private final LeaderboardService leaderboard;
    private final JdbcClient jdbc;
    private final AppProperties props;
    private final MeterRegistry metrics;
    private final Clock clock;

    /**
     * Holds a shared lock on the match row until commit. The ball transaction needs that row exclusively, so either
     * this prediction commits before the over's first ball or it sees the over as started and is refused.
     */
    @Transactional
    public PredictionResponse submit(String matchId, UUID userId, PredictionRequest req) {
        Bucket bucket = Bucket.parse(req.bucket()).orElseThrow(InvalidPredictionBucketException::new);
        Match match = matches.lockShared(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
        PredictionRules.check(req.innings(), req.over(), match.getMaxOvers(), props.prediction().lookaheadOvers(),
                openWindow(match));

        Instant now = clock.instant();
        // The unique constraint, not a prior SELECT, decides between simultaneous submissions.
        Long id = jdbc.sql("""
                insert into predictions (user_id, match_id, cycle_id, innings_number, over_number, bucket, created_at)
                values (?, ?, ?, ?, ?, ?, ?) on conflict on constraint uq_predictions do nothing returning id""")
                .params(userId, matchId, match.getCurrentCycle(), req.innings(), req.over(), bucket.label, Timestamp.from(now))
                .query(Long.class).optional().orElseThrow(DuplicatePredictionException::new);
        metrics.counter("prediction_submissions").increment();
        return new PredictionResponse(id, match.getCurrentCycle(), req.innings(), req.over(), bucket.label, "PENDING",
                null, null, null, now, null);
    }

    private Optional<PredictionWindow> openWindow(Match match) {
        if (match.getStatus() != MatchStatus.LIVE) {
            return Optional.empty();
        }
        Innings i = inningsRepository.findByCycleIdAndInningsNumber(match.getCurrentCycle(), match.getCurrentInnings())
                .orElseThrow();
        return PredictionWindow.next(i.getInningsNumber(), i.getLegalBalls(), i.getOverDeliveries(), match.getMaxOvers(),
                i.isCompleted());
    }

    @Transactional(readOnly = true)
    public MyPredictions mine(String matchId, UUID userId) {
        if (!matches.existsById(matchId)) {
            throw new MatchNotFoundException(matchId);
        }
        List<PredictionResponse> list = jdbc.sql("""
                select id, cycle_id, innings_number as innings, over_number as over, bucket, status, actual_runs,
                       actual_bucket, points, created_at, settled_at
                from predictions where user_id = ? and match_id = ? order by id desc limit ?""")
                .params(userId, matchId, HISTORY)
                .query((r, n) -> new PredictionResponse(r.getLong("id"), r.getLong("cycle_id"), r.getInt("innings"),
                        r.getInt("over"), r.getString("bucket"), r.getString("status"),
                        r.getObject("actual_runs", Integer.class), r.getString("actual_bucket"),
                        r.getObject("points", Integer.class), r.getTimestamp("created_at").toInstant(),
                        r.getTimestamp("settled_at") == null ? null : r.getTimestamp("settled_at").toInstant()))
                .list();
        return new MyPredictions(list, leaderboard.standing(matchId, userId).orElse(null));
    }
}
