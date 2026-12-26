package com.sahilkumar.krikbuzz.innings.service;

import com.sahilkumar.krikbuzz.cricket.InningsState;
import com.sahilkumar.krikbuzz.innings.entity.BattingStat;
import com.sahilkumar.krikbuzz.innings.entity.BowlingStat;
import com.sahilkumar.krikbuzz.innings.entity.Innings;
import com.sahilkumar.krikbuzz.player.Player;
import com.sahilkumar.krikbuzz.player.SquadDirectory;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Rebuilds the engine's view of an innings from persisted rows, which is why a restart needs no special handling. */
@Component
@RequiredArgsConstructor
public class InningsStateAssembler {

    private final SquadDirectory squads;

    public InningsState assemble(Innings i, int maxOvers, List<BattingStat> batting, List<BowlingStat> bowling) {
        Map<String, Integer> balls = new LinkedHashMap<>();
        bowlers(i.getBowlingTeamId()).forEach(id -> balls.put(id, 0));
        bowling.forEach(s -> balls.put(s.getPlayerId(), s.getLegalBalls()));
        return InningsState.builder()
                .inningsNumber(i.getInningsNumber()).maxOvers(maxOvers).target(i.getTarget())
                .runs(i.getTotalRuns()).wickets(i.getWickets()).legalBalls(i.getLegalBalls()).extras(i.getExtras())
                .striker(i.getStrikerId()).nonStriker(i.getNonStrikerId()).bowler(i.getCurrentBowlerId())
                .overDeliveries(i.getOverDeliveries()).overRuns(i.getOverRuns()).overWickets(i.getOverWickets())
                .battingOrder(battingOrder(i.getBattingTeamId())).nextBatterIndex(batting.size())
                .bowlerBalls(balls)
                .build();
    }

    public List<String> battingOrder(String teamId) {
        return squads.squad(teamId).stream().map(Player::getId).toList();
    }

    /** Specialists open the bowling; in the seeded squads they bat last. */
    public List<String> bowlers(String teamId) {
        return squads.squad(teamId).stream().filter(Player::canBowl)
                .sorted(Comparator.comparingInt(Player::getBattingOrder).reversed()).map(Player::getId).toList();
    }
}
