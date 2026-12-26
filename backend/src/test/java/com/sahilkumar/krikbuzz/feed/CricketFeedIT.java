package com.sahilkumar.krikbuzz.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahilkumar.krikbuzz.common.Exceptions.DependencyUnavailableException;
import com.sahilkumar.krikbuzz.common.Exceptions.MatchNotFoundException;
import com.sahilkumar.krikbuzz.common.Exceptions.RateLimitException;
import com.sahilkumar.krikbuzz.simulator.BallSimulator;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "krikbuzz.jwt.secret=local-integration-test-secret-local-integration-test-secret",
        "management.server.port=0", "krikbuzz.simulator.enabled=true"})
@Import(CricketFeedIT.Containers.class)
class CricketFeedIT {
    @TestConfiguration
    static class Containers {
        @Bean @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return new PostgreSQLContainer<>("postgres:17-alpine");
        }

        @Bean @ServiceConnection(name = "redis")
        GenericContainer<?> redis() {
            return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
        }
    }

    static final String ID = "3292ac85-5660-41d3-8e3b-f212d343a5de";
    @MockitoBean CricketDataClient client;
    @Autowired CricketFeed feed;
    @Autowired CricketStore store;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired ApplicationContext context;
    @Autowired TestRestTemplate http;

    @BeforeEach
    void setup() throws Exception {
        jdbc.sql("truncate cricket_requests, cricket_cache").update();
        jdbc.sql("update cricket_budget set remaining=100, reported_on=null").update();
        when(client.configured()).thenReturn(true);
        var rows = mapper.readTree("""
                [{"ms":"live","id":"bad"},
                 {"ms":"live","id":"%s","status":"Day 2 - Lunch","dateTimeGMT":"2026-10-11T08:00:00",
                  "t1":"Team One [ONE]","t2":"Two","t1s":"110/3 (28.1)","t1img":"https://invalid.example/a"}]
                """.formatted(ID));
        when(client.fetch("cricScore", null)).thenReturn(new CricketDataClient.Response(rows, 1, 100));
    }

    @Test
    void realFeedIsTheDefaultAndSurvivesRestart() {
        assertThat(context.getBeansOfType(BallSimulator.class)).isEmpty();
        var game = feed.list(false).getFirst();
        assertThat(game.simulated()).isFalse();
        assertThat(game.fixture().format()).isEqualTo("TEST");
        assertThat(game.fixture().teamA().image()).isNull();
        assertThat(game.fixture().teamA().shortName()).isEqualTo("ONE");
        assertThat(game.fixture().teamB().score()).isEmpty();
        var restarted = new CricketFeed(store, client, mapper, Clock.systemUTC());
        assertThat(restarted.get(ID).fixture()).isEqualTo(game.fixture());
        assertThat(http.getForObject("/api/matches", String.class)).contains(ID, "110/3 (28.1)").doesNotContain("demo", "apikey");
        assertThat(http.getForEntity("/api/matches/demo", String.class).getStatusCode().value()).isEqualTo(404);
        assertThat(http.getForEntity("/api/matches/" + ID + "/chat", String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(http.getForEntity("/api/matches/demo/chat", String.class).getStatusCode().value()).isEqualTo(404);
        verify(client, times(1)).fetch("cricScore", null);
    }

    @Test
    void providerOutageReturnsOnlyMarkedCachedData() {
        feed.list(false);
        jdbc.sql("update cricket_cache set fetched_at = now() - interval '1 hour'").update();
        jdbc.sql("update cricket_requests set requested_at = now() - interval '1 hour'").update();
        when(client.fetch("cricScore", null)).thenThrow(new DependencyUnavailableException("Offline"));
        assertThat(feed.get(ID).stale()).isTrue();
        assertThat(feed.get(ID).stale()).isTrue();
        verify(client, times(2)).fetch("cricScore", null);
        jdbc.sql("truncate cricket_cache, cricket_requests").update();
        assertThatThrownBy(() -> feed.list(false)).isInstanceOf(DependencyUnavailableException.class);
    }

    @Test
    void scorecardsRequireLoginAndAreReused() throws Exception {
        var card = mapper.readTree("{\"id\":\"" + ID + "\",\"scorecard\":[{\"inning\":\"One\"}]}");
        when(client.fetch("match_scorecard", ID)).thenReturn(new CricketDataClient.Response(card, 11, 100));
        assertThat(http.postForEntity("/api/matches/" + ID + "/scorecard", null, String.class)
                .getStatusCode().value()).isEqualTo(401);
        assertThatThrownBy(() -> feed.load("demo", true)).isInstanceOf(MatchNotFoundException.class);
        assertThat(feed.load(ID, true).data()).isEqualTo(card);
        assertThat(feed.load(ID, true).data()).isEqualTo(card);
        verify(client, times(1)).fetch("match_scorecard", ID);
        assertThat(jdbc.sql("select sum(cost) from cricket_requests").query(Integer.class).single()).isEqualTo(11);
    }

    @Test
    void reservesTheFeedAllowanceAndHonoursProviderUsage() {
        store.reserve("card:1", 10);
        store.reserve("card:2", 10);
        assertThatThrownBy(() -> store.reserve("card:3", 10)).isInstanceOf(RateLimitException.class);
        store.reserve("scores", 1);
        jdbc.sql("update cricket_budget set remaining=0").update();
        assertThatThrownBy(() -> store.reserve("refresh", 1)).isInstanceOf(RateLimitException.class);
    }
}
