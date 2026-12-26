package com.sahilkumar.krikbuzz.ai.summary;

import com.sahilkumar.krikbuzz.ai.LlmJson;
import com.sahilkumar.krikbuzz.ai.summary.InningsSummaryWriter.Written;
import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.OutboxService;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics.OverRuns;
import com.sahilkumar.krikbuzz.match.entity.Match;
import com.sahilkumar.krikbuzz.match.service.MatchQueryService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InningsSummaryService {

    public record InningsSummaryResponse(String type, String matchId, long cycleId, int innings, String battingTeamId,
                                         String summary, List<String> highlights, String source, Instant createdAt) {
    }

    private final MatchQueryService matches;
    private final JdbcClient jdbc;
    private final OutboxService outbox;
    private final ObjectMapper mapper;
    private final LlmJson json;

    public InningsFacts facts(long inningsId) {
        InningsCard card = matches.inningsCard(inningsId);
        List<OverRuns> overs = matches.overs(inningsId);
        return InningsFacts.from(card, overs);
    }

    /** The unique innings_id makes a repeated job a no-op, including its broadcast. */
    @Transactional
    public void save(String matchId, long inningsId, Written written, String source) {
        int inserted = jdbc.sql("""
                insert into innings_summaries (innings_id, summary, highlights, source) values (?, ?, ?, ?)
                on conflict (innings_id) do nothing""")
                .params(inningsId, written.summary(), json.write(written.highlights()), source).update();
        if (inserted == 1) {
            outbox.enqueue(matchId, EventType.INNINGS_SUMMARY, matchId + ":" + inningsId, find("s.innings_id = ?", inningsId).getFirst());
        }
    }

    /** Summaries for the current cycle and the one before it, newest first. */
    public List<InningsSummaryResponse> recent(String matchId) {
        Match match = matches.require(matchId);
        return match.getCurrentCycle() == null ? List.of()
                : find("i.match_id = ? and i.cycle_id >= (select coalesce(max(id), 0) from match_cycles where match_id = i.match_id and id < ?)",
                        matchId, match.getCurrentCycle());
    }

    private List<InningsSummaryResponse> find(String where, Object... params) {
        return jdbc.sql("""
                select i.match_id, i.cycle_id, i.innings_number, i.batting_team_id, s.summary, s.highlights, s.source, s.created_at
                from innings_summaries s join innings i on i.id = s.innings_id where\s""" + where + " order by i.id desc")
                .params(params)
                .query((r, n) -> new InningsSummaryResponse("innings_summary", r.getString("match_id"), r.getLong("cycle_id"),
                        r.getInt("innings_number"), r.getString("batting_team_id"), r.getString("summary"),
                        highlights(r.getString("highlights")), r.getString("source"), r.getTimestamp("created_at").toInstant()))
                .list();
    }

    private List<String> highlights(String stored) {
        try {
            return mapper.readValue(stored, new TypeReference<>() {
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
