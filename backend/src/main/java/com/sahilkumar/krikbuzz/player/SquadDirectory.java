package com.sahilkumar.krikbuzz.player;

import com.sahilkumar.krikbuzz.team.Team;
import com.sahilkumar.krikbuzz.team.TeamRef;
import com.sahilkumar.krikbuzz.team.TeamRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Teams and players only change through migrations, so one load per process avoids joins on every hot path. */
@Component
@RequiredArgsConstructor
public class SquadDirectory {

    private record Data(Map<String, TeamRef> teams, Map<String, Player> players, Map<String, List<Player>> squads) {
    }

    private final TeamRepository teamRepository;
    private final PlayerRepository playerRepository;
    private volatile Data data;

    public TeamRef team(String id) {
        return data().teams().get(id);
    }

    public PlayerRef player(String id) {
        return id == null ? null : new PlayerRef(id, data().players().get(id).getName());
    }

    public String name(String playerId) {
        return data().players().get(playerId).getName();
    }

    /** In batting order. */
    public List<Player> squad(String teamId) {
        return data().squads().get(teamId);
    }

    private Data data() {
        Data d = data;
        if (d == null) {
            List<Player> players = playerRepository.findAll();
            d = new Data(
                    teamRepository.findAll().stream().collect(Collectors.toMap(Team::getId,
                            t -> new TeamRef(t.getId(), t.getName(), t.getShortName()))),
                    players.stream().collect(Collectors.toMap(Player::getId, p -> p)),
                    players.stream().sorted(Comparator.comparingInt(Player::getBattingOrder))
                            .collect(Collectors.groupingBy(Player::getTeamId)));
            data = d;
        }
        return d;
    }
}
