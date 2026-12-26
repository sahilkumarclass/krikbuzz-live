package com.sahilkumar.krikbuzz.ball.service;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import com.sahilkumar.krikbuzz.ball.entity.Ball;
import com.sahilkumar.krikbuzz.ball.repository.BallRepository;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.cricket.BattingStatsCalculator;
import com.sahilkumar.krikbuzz.cricket.BowlingStatsCalculator;
import com.sahilkumar.krikbuzz.cricket.CricketEngine;
import com.sahilkumar.krikbuzz.cricket.DeliveryGenerator;
import com.sahilkumar.krikbuzz.cricket.DeliveryOutcome;
import com.sahilkumar.krikbuzz.cricket.DeliveryResult;
import com.sahilkumar.krikbuzz.cricket.InningsManager;
import com.sahilkumar.krikbuzz.cricket.InningsState;
import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.event.EventType;
import com.sahilkumar.krikbuzz.event.JobQueue;
import com.sahilkumar.krikbuzz.event.JobQueue.JobType;
import com.sahilkumar.krikbuzz.event.OutboxService;
import com.sahilkumar.krikbuzz.innings.entity.BattingStat;
import com.sahilkumar.krikbuzz.innings.entity.BowlingStat;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import com.sahilkumar.krikbuzz.innings.entity.InningsStatus;
import com.sahilkumar.krikbuzz.innings.repository.BattingStatRepository;
import com.sahilkumar.krikbuzz.innings.repository.BowlingStatRepository;
import com.sahilkumar.krikbuzz.innings.repository.InningsRepository;
import com.sahilkumar.krikbuzz.innings.service.InningsStateAssembler;
import com.sahilkumar.krikbuzz.match.entity.Match;
import com.sahilkumar.krikbuzz.match.entity.MatchCycle;
import com.sahilkumar.krikbuzz.match.entity.MatchStatus;
import com.sahilkumar.krikbuzz.match.repository.MatchRepository;
import com.sahilkumar.krikbuzz.match.service.MatchLifecycleService;
import com.sahilkumar.krikbuzz.prediction.service.OverResultRecorder;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only code path that bowls a ball. Scheduler and admin endpoint both come through here. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BallDeliveryService {

    public enum Trigger { SCHEDULED, ADMIN }

    /** @param ball null when another process already bowled the ball that was due */
    public record Receipt(BallEvent ball, Instant nextDeliveryAt) {
    }

    private final MatchRepository matches;
    private final InningsRepository inningsRepository;
    private final BattingStatRepository battingStats;
    private final BowlingStatRepository bowlingStats;
    private final BallRepository balls;
    private final InningsStateAssembler assembler;
    private final MatchLifecycleService lifecycle;
    private final OverResultRecorder overResults;
    private final DeliveryGenerator generator;
    private final BallEventMapper mapper;
    private final OutboxService outbox;
    private final JobQueue jobs;
    private final AppProperties props;
    private final Clock clock;

    @Transactional
    public Receipt deliver(String matchId, Trigger trigger) {
        // Everything below is serialised per match by this row lock, including across instances.
        Match match = matches.lockForDelivery(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
        Instant now = clock.instant();
        if (trigger == Trigger.SCHEDULED && now.isBefore(match.getNextDeliveryAt())) {
            return new Receipt(null, match.getNextDeliveryAt());
        }

        Innings innings = match.getStatus() == MatchStatus.LIVE
                ? inningsRepository.findByCycleIdAndInningsNumber(match.getCurrentCycle(), match.getCurrentInnings()).orElseThrow()
                : lifecycle.startCycle(match, now);
        List<BattingStat> batting = battingStats.findByInningsIdInOrderById(List.of(innings.getId()));
        List<BowlingStat> bowling = bowlingStats.findByInningsIdInOrderById(List.of(innings.getId()));
        InningsState before = assembler.assemble(innings, match.getMaxOvers(), batting, bowling);

        DeliveryResult result = CricketEngine.apply(before, generator.next());
        boolean matchCompleted = result.inningsCompleted() && innings.getInningsNumber() == 2;

        Ball ball = balls.save(toBall(match, innings, result, matchCompleted, now));
        applyToInnings(innings, result, now);
        applyToStats(innings, batting, bowling, before, result);
        overResults.record(innings, result);

        MatchCycle completedCycle = null;
        if (matchCompleted) {
            completedCycle = lifecycle.completeMatch(match, innings, now);
        } else if (result.inningsCompleted()) {
            lifecycle.openInnings(match, 2, innings.getBowlingTeamId(), innings.getBattingTeamId(),
                    InningsManager.targetFrom(innings.getTotalRuns()), now);
        }
        match.setNextDeliveryAt(nextDelivery(match.getNextDeliveryAt(), now));
        match.setUpdatedAt(now);

        BallEvent event = mapper.toEvent(toRow(ball, innings, match.getMaxOvers()));
        publish(match, innings, before, result, event, completedCycle);
        log.debug("ball matchId={} cycleId={} seq={} trigger={}", matchId, ball.getCycleId(), ball.getSeq(), trigger);
        return new Receipt(event, match.getNextDeliveryAt());
    }

    /** Keeps a steady cadence instead of adding processing time to every interval; never tries to catch up a backlog. */
    private Instant nextDelivery(Instant due, Instant now) {
        Instant steady = due.plusMillis(props.simulator().intervalMs());
        Instant fromNow = now.plusMillis(props.simulator().intervalMs());
        return steady.isAfter(now) && steady.isBefore(fromNow) ? steady : fromNow;
    }

    private static Ball toBall(Match match, Innings innings, DeliveryResult r, boolean matchCompleted, Instant now) {
        DeliveryOutcome o = r.outcome();
        InningsState after = r.stateAfter();
        return Ball.builder()
                .matchId(match.getId()).cycleId(match.getCurrentCycle()).inningsId(innings.getId())
                .seq(match.allocateSeq())
                .overNumber(r.overNumber()).deliveryNumber(r.deliveryNumber()).legalBallNumber(r.legalBallNumber())
                .batsmanId(r.striker()).nonStrikerId(r.nonStriker()).bowlerId(r.bowler())
                .batRuns(o.batRuns()).extraRuns(o.extraRuns()).extraType(o.extraType()).totalRuns(o.totalRuns())
                .isLegal(o.isLegal()).isWicket(o.isWicket()).wicketType(o.wicketType()).dismissedPlayerId(r.dismissed())
                .scoreAfter(after.runs()).wicketsAfter(after.wickets()).legalBallsAfter(after.legalBalls())
                .nextStrikerId(after.striker()).nextNonStrikerId(after.nonStriker()).nextBowlerId(after.bowler())
                .inningsCompleted(r.inningsCompleted()).matchCompleted(matchCompleted)
                .createdAt(now)
                .build();
    }

    private static BallRow toRow(Ball b, Innings i, int maxOvers) {
        return new BallRow(b.getMatchId(), b.getSeq(), b.getCycleId(), i.getInningsNumber(), i.getBattingTeamId(),
                i.getTarget(), maxOvers, b.getOverNumber(), b.getDeliveryNumber(), b.getBatsmanId(),
                b.getNonStrikerId(), b.getBowlerId(), b.getBatRuns(), b.getExtraRuns(),
                b.getExtraType() == null ? null : b.getExtraType().name(), b.getTotalRuns(), b.isLegal(), b.isWicket(),
                b.getWicketType() == null ? null : b.getWicketType().name(), b.getDismissedPlayerId(),
                b.getScoreAfter(), b.getWicketsAfter(), b.getLegalBallsAfter(), b.getNextStrikerId(),
                b.getNextNonStrikerId(), b.getNextBowlerId(), b.isInningsCompleted(), b.isMatchCompleted(), null,
                b.getCreatedAt());
    }

    private static void applyToInnings(Innings innings, DeliveryResult r, Instant now) {
        InningsState s = r.stateAfter();
        innings.setTotalRuns(s.runs());
        innings.setWickets(s.wickets());
        innings.setLegalBalls(s.legalBalls());
        innings.setExtras(s.extras());
        innings.setStrikerId(s.striker());
        innings.setNonStrikerId(s.nonStriker());
        innings.setCurrentBowlerId(s.bowler());
        innings.setOverDeliveries(s.overDeliveries());
        innings.setOverRuns(s.overRuns());
        innings.setOverWickets(s.overWickets());
        if (r.inningsCompleted()) {
            innings.setStatus(InningsStatus.COMPLETED);
            innings.setCompletedAt(now);
        }
    }

    private void applyToStats(Innings innings, List<BattingStat> batting, List<BowlingStat> bowling,
                              InningsState before, DeliveryResult r) {
        BattingStat striker = batting.stream().filter(b -> b.getPlayerId().equals(r.striker())).findFirst().orElseThrow();
        BattingStatsCalculator bat = BattingStatsCalculator.forStriker(r.outcome());
        striker.setRuns(striker.getRuns() + bat.runs());
        striker.setBallsFaced(striker.getBallsFaced() + bat.ballsFaced());
        striker.setFours(striker.getFours() + bat.fours());
        striker.setSixes(striker.getSixes() + bat.sixes());
        if (r.dismissed() != null) {
            striker.setOut(true);
            striker.setDismissalType(r.outcome().wicketType().name());
            striker.setDismissedBy(r.outcome().wicketType().creditedToBowler() ? r.bowler() : null);
            if (before.nextBatterIndex() < before.battingOrder().size()) {
                BattingStat incoming = new BattingStat(innings.getId(), before.battingOrder().get(before.nextBatterIndex()));
                incoming.setBattingPosition(before.nextBatterIndex() + 1);
                battingStats.save(incoming);
            }
        }

        BowlingStat bowler = bowling.stream().filter(b -> b.getPlayerId().equals(r.bowler())).findFirst()
                .orElseGet(() -> bowlingStats.save(new BowlingStat(innings.getId(), r.bowler())));
        BowlingStatsCalculator bowl = BowlingStatsCalculator.forBowler(r.outcome());
        bowler.setLegalBalls(bowler.getLegalBalls() + bowl.legalBalls());
        bowler.setRunsConceded(bowler.getRunsConceded() + bowl.runsConceded());
        bowler.setWickets(bowler.getWickets() + bowl.wickets());
        bowler.setWides(bowler.getWides() + bowl.wides());
        bowler.setNoBalls(bowler.getNoBalls() + bowl.noBalls());
    }

    private void publish(Match match, Innings innings, InningsState before, DeliveryResult r, BallEvent ball,
                         MatchCycle completedCycle) {
        String id = match.getId();
        String overKey = id + ":" + ball.cycleId() + ":" + ball.innings() + ":" + ball.overNumber();
        String inningsKey = id + ":" + ball.cycleId() + ":" + ball.innings();

        outbox.enqueue(id, EventType.BALL, id + ":" + ball.seq(), ball);
        jobs.enqueue(JobType.COMMENTARY, id, ball.seq(), id + ":" + ball.seq(), "{}");
        if (ball.isWicket()) {
            jobs.enqueue(JobType.WICKET_PUSH, id, ball.seq(), id + ":" + ball.seq(), "{}");
        }

        if (r.startsOver()) {
            outbox.enqueue(id, EventType.PREDICTION_LOCKED, overKey, OutboxService.body(EventType.PREDICTION_LOCKED, id,
                    "ballSeq", ball.seq(), "innings", ball.innings(), "over", ball.overNumber()));
        }
        Optional<PredictionWindow> opened = PredictionWindow.next(before.inningsNumber(), before.legalBalls(),
                before.overDeliveries(), before.maxOvers(), false);
        if (ball.prediction().open() && !opened.equals(Optional.of(
                new PredictionWindow(ball.prediction().innings(), ball.prediction().over())))) {
            outbox.enqueue(id, EventType.PREDICTION_OPEN,
                    id + ":" + ball.cycleId() + ":" + ball.prediction().innings() + ":" + ball.prediction().over(),
                    OutboxService.body(EventType.PREDICTION_OPEN, id, "ballSeq", ball.seq(),
                            "innings", ball.prediction().innings(), "over", ball.prediction().over()));
        }
        if (r.completedOver() != null) {
            outbox.enqueue(id, EventType.OVER_COMPLETED, overKey, OutboxService.body(EventType.OVER_COMPLETED, id,
                    "ballSeq", ball.seq(), "innings", ball.innings(), "over", ball.overNumber(),
                    "runs", r.completedOver().runs(), "wickets", r.completedOver().wickets(), "score", ball.score()));
        }
        if (r.inningsCompleted()) {
            outbox.enqueue(id, EventType.INNINGS_COMPLETED, inningsKey, OutboxService.body(EventType.INNINGS_COMPLETED, id,
                    "ballSeq", ball.seq(), "innings", ball.innings(), "reason", r.inningsEnd().name(),
                    "score", ball.score()));
            jobs.enqueue(JobType.INNINGS_SUMMARY, id, ball.seq(), inningsKey, String.valueOf(innings.getId()));
        }
        if (completedCycle != null) {
            outbox.enqueue(id, EventType.MATCH_COMPLETED, id + ":" + ball.cycleId(),
                    OutboxService.body(EventType.MATCH_COMPLETED, id, "ballSeq", ball.seq(),
                            "cycleId", ball.cycleId(), "winnerTeamId", completedCycle.getWinnerTeamId(),
                            "result", completedCycle.getResultText()));
        }
    }
}
