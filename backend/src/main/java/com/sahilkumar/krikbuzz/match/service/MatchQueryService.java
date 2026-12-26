package com.sahilkumar.krikbuzz.match.service;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.repository.BallHistoryDao;
import com.sahilkumar.krikbuzz.ball.service.BallEventMapper;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.cricket.OverManager;
import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.cricket.ScoreCalculator;
import com.sahilkumar.krikbuzz.innings.entity.BattingStat;
import com.sahilkumar.krikbuzz.innings.entity.BowlingStat;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import com.sahilkumar.krikbuzz.innings.repository.BattingStatRepository;
import com.sahilkumar.krikbuzz.innings.repository.BowlingStatRepository;
import com.sahilkumar.krikbuzz.innings.repository.InningsRepository;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.sahilkumar.krikbuzz.match.dto.MatchSnapshot;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics.InningsStatistics;
import com.sahilkumar.krikbuzz.match.dto.MatchStatistics.OverRuns;
import com.sahilkumar.krikbuzz.match.dto.MatchSummary;
import com.sahilkumar.krikbuzz.match.entity.Match;
import com.sahilkumar.krikbuzz.match.entity.MatchCycle;
import com.sahilkumar.krikbuzz.match.entity.MatchStatus;
import com.sahilkumar.krikbuzz.match.repository.MatchCycleRepository;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import com.sahilkumar.krikbuzz.player.Player;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Reads run at REPEATABLE READ so that several queries describe the same ball. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class MatchQueryService {

    private static final int RECENT_BALLS = 60;

    private final MatchRepository matches;
    private final MatchCycleRepository cycles;
    private final InningsRepository inningsRepository;
    private final BattingStatRepository battingStats;
    private final BowlingStatRepository bowlingStats;
    private final BallHistoryDao history;
    private final BallEventMapper mapper;
    private final SquadDirectory squads;
    private final JdbcClient jdbc;
    private final Clock clock;

    public List<MatchSummary> list() {
        return matches.findAll().stream().sorted(Comparator.comparing(Match::getId))
                .map(m -> summarize(m, cycleOf(m), inningsOf(m))).toList();
    }

    public MatchSnapshot snapshot(String matchId) {
        Match match = require(matchId);
        List<Innings> innings = inningsOf(match);
        List<BallEvent> recent = match.getCurrentCycle() == null ? List.of()
                : history.latest(match.getCurrentCycle(), matchId, RECENT_BALLS).stream().map(mapper::toEvent).toList();
        return new MatchSnapshot(summarize(match, cycleOf(match), innings), cards(innings), recent,
                previousResult(match), clock.instant());
    }

    public List<InningsCard> scorecard(String matchId) {
        return cards(inningsOf(require(matchId)));
    }

    public MatchStatistics statistics(String matchId) {
        Match match = require(matchId);
        List<Innings> innings = inningsOf(match);
        List<InningsStatistics> stats = innings.stream().map(i -> {
            List<OverRuns> overs = overs(i.getId());
            return jdbc.sql("""
                    select (count(*) filter (where bat_runs = 4))::int as fours, (count(*) filter (where bat_runs = 6))::int as sixes,
                           (count(*) filter (where total_runs = 0))::int as dots
                    from balls where innings_id = ?""").param(i.getId())
                    .query((r, n) -> new InningsStatistics(i.getInningsNumber(), i.getBattingTeamId(), r.getInt("fours"),
                            r.getInt("sixes"), r.getInt("dots"), i.getExtras(), overs)).single();
        }).toList();
        return new MatchStatistics(match.getCurrentCycle() == null ? 0 : match.getCurrentCycle(), match.getLastSeq(), stats);
    }

    public List<OverRuns> overs(long inningsId) {
        return jdbc.sql("""
                select over_number as over, sum(total_runs)::int as runs,
                       (count(*) filter (where is_wicket))::int as wickets,
                       count(*) filter (where is_legal) = 6 as complete
                from balls where innings_id = ? group by over_number order by over_number""")
                .param(inningsId).query(OverRuns.class).list();
    }

    public InningsCard inningsCard(long inningsId) {
        return cards(List.of(inningsRepository.findById(inningsId).orElseThrow())).getFirst();
    }

    public Match require(String matchId) {
        return matches.findById(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
    }

    private MatchCycle cycleOf(Match m) {
        return m.getCurrentCycle() == null ? null : cycles.findById(m.getCurrentCycle()).orElseThrow();
    }

    private List<Innings> inningsOf(Match m) {
        return m.getCurrentCycle() == null ? List.of()
                : inningsRepository.findByCycleIdInOrderByInningsNumber(List.of(m.getCurrentCycle()));
    }

    /** Result of the previous cycle, so the result stays visible after the match loops. */
    private String previousResult(Match m) {
        return jdbc.sql("""
                select result_text from match_cycles where match_id = ? and status = 'COMPLETED'
                order by cycle_number desc limit 1""").param(m.getId()).query(String.class).optional().orElse(null);
    }

    private MatchSummary summarize(Match m, MatchCycle cycle, List<Innings> innings) {
        boolean completed = m.getStatus() == MatchStatus.COMPLETED;
        Optional<Innings> current = innings.stream().filter(i -> i.getInningsNumber() == m.getCurrentInnings()).findFirst();
        int runs = current.map(Innings::getTotalRuns).orElse(0);
        int balls = current.map(Innings::getLegalBalls).orElse(0);
        Integer target = current.map(Innings::getTarget).orElse(null);
        Optional<PredictionWindow> window = completed ? Optional.empty()
                : current.isEmpty() ? Optional.empty()
                : PredictionWindow.next(m.getCurrentInnings(), balls, current.get().getOverDeliveries(), m.getMaxOvers(), false);
        return new MatchSummary(m.getId(), "T" + m.getMaxOvers(), true, m.getStatus().name(),
                squads.team(m.getTeamAId()), squads.team(m.getTeamBId()),
                m.getCurrentCycle(), cycle == null ? null : cycle.getCycleNumber(), m.getMaxOvers(), m.getLastSeq(),
                m.getCurrentInnings(),
                current.map(i -> squads.team(i.getBattingTeamId())).orElse(null),
                current.map(i -> squads.team(i.getBowlingTeamId())).orElse(null),
                new BallEvent.Score(runs, current.map(Innings::getWickets).orElse(0), balls, OverManager.notation(balls),
                        ScoreCalculator.runRate(runs, balls)),
                balls, OverManager.notation(balls), target,
                target == null ? null : Math.max(0, target - runs), m.getMaxOvers() * 6 - balls,
                ScoreCalculator.requiredRunRate(target, runs, balls, m.getMaxOvers()),
                window.map(PredictionWindow::innings).orElse(null), window.map(PredictionWindow::over).orElse(null),
                window.isPresent(), cycle == null ? null : cycle.getResultText());
    }

    private List<InningsCard> cards(List<Innings> innings) {
        List<Long> ids = innings.stream().map(Innings::getId).toList();
        List<BattingStat> batting = battingStats.findByInningsIdInOrderById(ids);
        List<BowlingStat> bowling = bowlingStats.findByInningsIdInOrderById(ids);
        return innings.stream().map(i -> card(i,
                batting.stream().filter(b -> b.getInningsId().equals(i.getId())).toList(),
                bowling.stream().filter(b -> b.getInningsId().equals(i.getId())).toList())).toList();
    }

    private InningsCard card(Innings i, List<BattingStat> batting, List<BowlingStat> bowling) {
        Set<String> batted = batting.stream().map(BattingStat::getPlayerId).collect(Collectors.toSet());
        return new InningsCard(i.getInningsNumber(), i.getStatus().name(), squads.team(i.getBattingTeamId()),
                squads.team(i.getBowlingTeamId()), i.getTotalRuns(), i.getWickets(), i.getLegalBalls(),
                OverManager.notation(i.getLegalBalls()), ScoreCalculator.runRate(i.getTotalRuns(), i.getLegalBalls()),
                i.getExtras(), i.getTarget(), squads.player(i.getStrikerId()), squads.player(i.getNonStrikerId()),
                squads.player(i.getCurrentBowlerId()),
                batting.stream().map(b -> new InningsCard.Batter(squads.player(b.getPlayerId()), b.getRuns(),
                        b.getBallsFaced(), b.getFours(), b.getSixes(),
                        ScoreCalculator.strikeRate(b.getRuns(), b.getBallsFaced()), b.isOut(), b.getDismissalType(),
                        squads.player(b.getDismissedBy()))).toList(),
                bowling.stream().map(b -> new InningsCard.Bowler(squads.player(b.getPlayerId()), b.getLegalBalls(),
                        OverManager.notation(b.getLegalBalls()), b.getRunsConceded(), b.getWickets(), b.getWides(),
                        b.getNoBalls(), ScoreCalculator.runRate(b.getRunsConceded(), b.getLegalBalls()))).toList(),
                squads.squad(i.getBattingTeamId()).stream().map(Player::getId).filter(p -> !batted.contains(p))
                        .map(squads::player).toList());
    }
}
