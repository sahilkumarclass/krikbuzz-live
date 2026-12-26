package com.sahilkumar.krikbuzz.leaderboard;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@Profile("simulator-test")
@RestController
@RequiredArgsConstructor
public class LeaderboardController {

    private final LeaderboardService leaderboard;

    @GetMapping("/api/matches/{id}/leaderboard")
    List<LeaderboardEntry> top(@PathVariable String id) {
        return leaderboard.top(id);
    }
}
