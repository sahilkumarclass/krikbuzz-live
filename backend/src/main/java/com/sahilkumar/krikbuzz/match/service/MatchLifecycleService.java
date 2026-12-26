package com.sahilkumar.krikbuzz.match.service;

import com.sahilkumar.krikbuzz.cricket.InningsManager;
import com.sahilkumar.krikbuzz.cricket.InningsState;
import com.sahilkumar.krikbuzz.cricket.MatchResultCalculator;
import com.sahilkumar.krikbuzz.cricket.MatchResultCalculator.Result;
import com.sahilkumar.krikbuzz.cricket.MatchResultCalculator.Side;
import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.OutboxService;
import com.sahilkumar.krikbuzz.innings.entity.BattingStat;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import com.sahilkumar.krikbuzz.innings.entity.InningsStatus;
import com.sahilkumar.krikbuzz.innings.repository.BattingStatRepository;
import com.sahilkumar.krikbuzz.innings.repository.InningsRepository;
import com.sahilkumar.krikbuzz.innings.service.InningsStateAssembler;
import com.sahilkumar.krikbuzz.match.entity.Match;
import com.sahilkumar.krikbuzz.match.entity.MatchCycle;
import com.sahilkumar.krikbuzz.match.entity.MatchStatus;
import com.sahilkumar.krikbuzz.match.repository.MatchCycleRepository;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Cycle and innings transitions. Always runs inside the delivery transaction, under the match lock. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class MatchLifecycleService {

    private final MatchCycleRepository cycles;
    private final InningsRepository inningsRepository;
    private final BattingStatRepository battingStats;
    private final InningsStateAssembler assembler;
    private final SquadDirectory squads;
    private final OutboxService outbox;

    /** Starts the next play-through. Teams alternate who bats first. */
    public Innings startCycle(Match match, Instant now) {
        int number = cycles.findFirstByMatchIdOrderByCycleNumberDesc(match.getId())
                .map(c -> c.getCycleNumber() + 1).orElse(1);
        MatchCycle cycle = new MatchCycle();
        cycle.setMatchId(match.getId());
        cycle.setCycleNumber(number);
        cycle.setStatus(MatchStatus.LIVE);
        cycle.setStartedAt(now);
        cycles.saveAndFlush(cycle);

        match.setCurrentCycle(cycle.getId());
        match.setStatus(MatchStatus.LIVE);
        boolean teamAFirst = number % 2 == 1;
        String batting = teamAFirst ? match.getTeamAId() : match.getTeamBId();
        String bowling = teamAFirst ? match.getTeamBId() : match.getTeamAId();
        if (number > 1) {
            outbox.enqueue(match.getId(), EventType.MATCH_RESTARTED, match.getId() + ":" + cycle.getId(),
                    OutboxService.body(EventType.MATCH_RESTARTED, match.getId(), "cycleId", cycle.getId(),
                            "cycleNumber", number, "battingTeamId", batting));
        }
        return openInnings(match, 1, batting, bowling, null, now);
    }

    public Innings openInnings(Match match, int number, String batting, String bowling, Integer target, Instant now) {
        InningsState state = InningsManager.open(number, match.getMaxOvers(), target,
                assembler.battingOrder(batting), assembler.bowlers(bowling));
        Innings innings = new Innings();
        innings.setMatchId(match.getId());
        innings.setCycleId(match.getCurrentCycle());
        innings.setInningsNumber(number);
        innings.setBattingTeamId(batting);
        innings.setBowlingTeamId(bowling);
        innings.setTarget(target);
        innings.setStrikerId(state.striker());
        innings.setNonStrikerId(state.nonStriker());
        innings.setCurrentBowlerId(state.bowler());
        innings.setStatus(InningsStatus.LIVE);
        innings.setStartedAt(now);
        inningsRepository.save(innings);
        int position = 1;
        for (String opener : List.of(state.striker(), state.nonStriker())) {
            BattingStat stat = new BattingStat(innings.getId(), opener);
            stat.setBattingPosition(position++);
            battingStats.save(stat);
        }
        match.setCurrentInnings(number);
        return innings;
    }

    public MatchCycle completeMatch(Match match, Innings second, Instant now) {
        Innings first = inningsRepository.findByCycleIdAndInningsNumber(match.getCurrentCycle(), 1).orElseThrow();
        Result result = MatchResultCalculator.calculate(first.getTotalRuns(), second.getTotalRuns(), second.getWickets());
        MatchCycle cycle = cycles.findById(match.getCurrentCycle()).orElseThrow();
        cycle.setStatus(MatchStatus.COMPLETED);
        cycle.setCompletedAt(now);
        cycle.setWinnerTeamId(result.winner()
                .map(side -> side == Side.BATTED_FIRST ? first.getBattingTeamId() : second.getBattingTeamId())
                .orElse(null));
        cycle.setResultText(result.describe(squads.team(first.getBattingTeamId()).name(),
                squads.team(second.getBattingTeamId()).name()));
        match.setStatus(MatchStatus.COMPLETED);
        return cycle;
    }
}
