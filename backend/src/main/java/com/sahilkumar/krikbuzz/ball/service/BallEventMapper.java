package com.sahilkumar.krikbuzz.ball.service;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.ball.dto.BallRow;
import com.sahilkumar.krikbuzz.cricket.OverManager;
import com.sahilkumar.krikbuzz.cricket.PredictionWindow;
import com.sahilkumar.krikbuzz.cricket.ScoreCalculator;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BallEventMapper {

    private final SquadDirectory squads;
    private final TemplateCommentary template;

    public BallEvent toEvent(BallRow b) {
        int legalBefore = b.legalBallsAfter() - (b.legal() ? 1 : 0);
        boolean overCompleted = b.legal() && b.legalBallsAfter() % OverManager.BALLS_PER_OVER == 0;
        Optional<PredictionWindow> window = b.matchCompleted() ? Optional.empty()
                : PredictionWindow.next(b.innings(), b.legalBallsAfter(), overCompleted ? 0 : b.deliveryNumber(),
                        b.maxOvers(), b.inningsCompleted());
        return new BallEvent("ball", b.matchId(), b.seq(), b.cycleId(), b.innings(),
                b.overNumber() - 1, legalBefore % OverManager.BALLS_PER_OVER + 1,
                b.overNumber(), b.deliveryNumber(), b.battingTeamId(),
                squads.player(b.batsmanId()), squads.player(b.nonStrikerId()), squads.player(b.bowlerId()),
                b.batRuns(), b.extraRuns(), b.extraType(), b.totalRuns(), b.legal(), b.wicket(), b.wicketType(),
                squads.player(b.dismissedId()),
                new BallEvent.Score(b.scoreAfter(), b.wicketsAfter(), b.legalBallsAfter(),
                        OverManager.notation(b.legalBallsAfter()),
                        ScoreCalculator.runRate(b.scoreAfter(), b.legalBallsAfter())),
                b.target(),
                new BallEvent.After(squads.player(b.nextStrikerId()), squads.player(b.nextNonStrikerId()),
                        squads.player(b.nextBowlerId())),
                b.inningsCompleted(), b.matchCompleted(),
                new BallEvent.Prediction(window.map(PredictionWindow::innings).orElse(null),
                        window.map(PredictionWindow::over).orElse(null), window.isPresent()),
                b.commentary() != null ? b.commentary() : template.describe(b),
                b.commentary() != null ? "AI" : "TEMPLATE",
                b.createdAt());
    }
}
