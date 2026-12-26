package com.sahilkumar.krikbuzz.ball.service;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.repository.BallHistoryDao;
import com.sahilkumar.krikbuzz.common.Exceptions.InvalidSequenceException;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Ordered, gap-free reads of persisted balls for REST history, WebSocket replay and gap recovery. */
@Service
@RequiredArgsConstructor
public class BallReplayService {

    public static final int PAGE = 500;

    private final BallHistoryDao history;
    private final BallEventMapper mapper;
    private final MatchRepository matches;

    public long latestSeq(String matchId) {
        return matches.findLastSeq(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
    }

    public List<BallEvent> page(String matchId, long after, long upTo) {
        return history.page(matchId, after, upTo, PAGE).stream().map(mapper::toEvent).toList();
    }

    /** @return the parsed value, or null when absent */
    public static Long parseSince(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long since = Long.parseLong(raw.strip());
            if (since >= 0) {
                return since;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new InvalidSequenceException();
    }
}
