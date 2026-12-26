package com.sahilkumar.krikbuzz.feed;

import com.sahilkumar.krikbuzz.ai.ask.AskController.AskRequest;
import com.sahilkumar.krikbuzz.feed.CricketFeed.Details;
import com.sahilkumar.krikbuzz.feed.CricketFeed.Game;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!simulator-test")
@RequestMapping("/api/matches")
@RequiredArgsConstructor
class CricketController {
    private final CricketFeed feed;

    @GetMapping
    List<Game> list() {
        return feed.list(false);
    }

    @GetMapping("/{id}")
    Game get(@PathVariable String id) {
        return feed.get(id);
    }

    @PostMapping("/refresh")
    @SecurityRequirement(name = "bearer")
    List<Game> refresh() {
        return feed.list(true);
    }

    record Scorecard(Game match, Details info, Details card) {}

    @GetMapping("/{id}/scorecard")
    Scorecard scorecard(@PathVariable String id) {
        return new Scorecard(feed.get(id), feed.cached("info:" + id).orElse(null),
                feed.cached("card:" + id).orElse(null));
    }

    @PostMapping("/{id}/info")
    @SecurityRequirement(name = "bearer")
    Details details(@PathVariable String id) {
        return feed.load(id, false);
    }

    @PostMapping("/{id}/scorecard")
    @SecurityRequirement(name = "bearer")
    Details players(@PathVariable String id) {
        return feed.load(id, true);
    }

    @PostMapping("/{id}/ask")
    @SecurityRequirement(name = "bearer")
    Map<String, Object> ask(@PathVariable String id, @Valid @RequestBody AskRequest request) {
        Game game = feed.get(id);
        Fixture f = game.fixture();
        String q = request.question().toLowerCase(Locale.ROOT);
        String answer;
        if (q.matches(".*(when|start time|date).*")) {
            answer = "Scheduled start: " + f.startsAt().toString().replace("T", " ").replace("Z", " UTC");
        } else if (q.matches(".*(series|league|tournament).*")) {
            answer = f.series().isBlank() ? "The series has not been reported." : f.series();
        } else if (q.matches(".*(score|status|result|who won|summary|how many runs|how many wickets).*")) {
            answer = line(f.teamA()) + " · " + line(f.teamB()) + ". " + f.statusText();
        } else if (q.matches(".*(where|venue|ground).*")) {
            answer = feed.cached("info:" + id).or(() -> feed.cached("card:" + id))
                    .map(d -> d.data().path("venue").asText()).filter(v -> !v.isBlank())
                    .orElse("Load match details to check the venue.");
        } else {
            answer = "I can answer questions about the current score, status, start time, venue and series.";
        }
        return Map.of("answer", answer, "updatedAt", game.updatedAt(), "resolvedBy", "CricketData");
    }

    private static String line(Fixture.Team team) {
        return team.name() + (team.score().isBlank() ? " (no score reported)" : " " + team.score());
    }
}
