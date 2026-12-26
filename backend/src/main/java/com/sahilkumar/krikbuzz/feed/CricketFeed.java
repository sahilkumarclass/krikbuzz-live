package com.sahilkumar.krikbuzz.feed;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahilkumar.krikbuzz.common.ApiException;
import com.sahilkumar.krikbuzz.common.Exceptions.DependencyUnavailableException;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.feed.CricketStore.Cached;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!simulator-test")
@RequiredArgsConstructor
class CricketFeed {
    static final Duration INTERVAL = Duration.ofMinutes(20);
    private final CricketStore store;
    private final CricketDataClient client;
    private final ObjectMapper mapper;
    private final Clock clock;

    record Game(@JsonUnwrapped Fixture fixture, String source, boolean simulated, Instant updatedAt,
                Instant refreshAt, boolean stale) {}
    record Details(Instant updatedAt, JsonNode data) {}

    synchronized List<Game> list(boolean force) {
        if (!client.configured()) throw new DependencyUnavailableException("Set CRICKET_DATA_API_KEY in the server .env file.");
        Cached cached = store.read("scores").orElse(null);
        boolean stale = false;
        if (cached == null || !clock.instant().isBefore(cached.at().plus(INTERVAL)) || force) {
            try {
                boolean extra = force && cached != null && clock.instant().isBefore(cached.at().plus(INTERVAL));
                store.reserve(extra ? "refresh" : "scores", 1);
                var response = client.fetch("cricScore", null);
                List<Fixture> games = parse(response.data());
                Cached fresh = new Cached(mapper.writeValueAsString(games), clock.instant());
                store.save("scores", fresh, games, response);
                cached = fresh;
            } catch (ApiException e) {
                if (force || cached == null) throw e;
                stale = true;
            } catch (JsonProcessingException e) {
                throw new DependencyUnavailableException("Unable to save CricketData scores.");
            }
        }
        return expand(cached, stale);
    }

    static List<Fixture> parse(JsonNode data) {
        List<Fixture> games = new ArrayList<>();
        if (data.isArray()) data.forEach(row -> Fixture.from(row).ifPresent(games::add));
        if (!data.isArray() || (!data.isEmpty() && games.isEmpty())) {
            throw new DependencyUnavailableException("CricketData returned an unreadable fixture list.");
        }
        games.sort(Comparator.comparingInt((Fixture m) -> switch (m.status()) {
            case "LIVE" -> 0;
            case "SCHEDULED" -> 1;
            default -> 2;
        }).thenComparingLong(m -> m.startsAt().getEpochSecond() * (m.status().equals("SCHEDULED") ? 1 : -1)));
        return games;
    }

    private List<Game> expand(Cached cached, boolean stale) {
        try {
            List<Fixture> fixtures = mapper.readValue(cached.payload(), new TypeReference<>() {});
            return fixtures.stream().map(f -> new Game(f, "CricketData", false, cached.at(),
                    cached.at().plus(INTERVAL), stale)).toList();
        } catch (JsonProcessingException e) {
            throw new DependencyUnavailableException("Unable to read saved CricketData scores.");
        }
    }

    Game get(String id) {
        return list(false).stream().filter(g -> g.fixture().id().equals(id)).findFirst()
                .orElseThrow(() -> new MatchNotFoundException(id));
    }

    // Fetch details only for a known fixture. Never use the request path as a provider URL.
    synchronized Details load(String id, boolean scorecard) {
        Fixture game = get(id).fixture();
        String key = (scorecard ? "card:" : "info:") + id;
        Optional<Details> stored = cached(key);
        if (stored.isPresent() && (game.status().equals("COMPLETED") && stored.get().data().path("matchEnded").asBoolean()
                || stored.get().updatedAt().plus(INTERVAL).isAfter(clock.instant()))) return stored.get();

        store.reserve(key, scorecard ? 10 : 1);
        var response = client.fetch(scorecard ? "match_scorecard" : "match_info", id);
        JsonNode data = response.data();
        if (!id.equals(data.path("id").asText()) || (scorecard &&
                (!data.path("scorecard").isArray() || data.path("scorecard").isEmpty()))) {
            throw new DependencyUnavailableException("CricketData has no detailed data for this match yet.");
        }
        Instant now = clock.instant();
        store.save(key, new Cached(data.toString(), now), List.of(), response);
        return new Details(now, data);
    }

    Optional<Details> cached(String key) {
        return store.read(key).map(entry -> {
            try {
                return new Details(entry.at(), mapper.readTree(entry.payload()));
            } catch (JsonProcessingException e) {
                throw new DependencyUnavailableException("Unable to read saved match details.");
            }
        });
    }
}
