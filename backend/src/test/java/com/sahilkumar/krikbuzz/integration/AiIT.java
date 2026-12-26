package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.ai.summary.InningsSummaryService;
import com.sahilkumar.krikbuzz.ai.summary.InningsSummaryWriter.Written;
import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.cricket.DeliveryOutcome;
import com.sahilkumar.krikbuzz.match.dto.InningsCard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

class AiIT extends IntegrationTest {

    private static final Duration SOON = Duration.ofSeconds(15);

    @Autowired ObjectMapper mapper;
    @Autowired InningsSummaryService summaries;

    private JsonNode ask(String question) {
        var res = call(HttpMethod.POST, "/api/matches/demo/ask", fan().token(), Map.of("question", question));
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        return res.getBody();
    }

    private void route(String json) {
        llm.reply = (s, u) -> json;
    }

    private long sum(String expression) {
        return count("select coalesce(" + expression + ", 0) from balls where cycle_id = (select current_cycle from matches where id = 'demo')");
    }

    private void bowlSome() {
        finishMatch();
        for (int i = 0; i < 45; i++) {
            bowlRandom();
        }
    }

    @Test
    void answersMatchTheStoredBalls() {
        bowlSome();
        List<InningsCard> cards = matches.scorecard(MATCH);
        var top = cards.getFirst().batting().stream().max(java.util.Comparator.comparingInt(InningsCard.Batter::runs)).orElseThrow();

        route("{\"tool\": \"GET_TOP_SCORER\"}");
        assertThat(ask("Who is the top scorer?").path("answer").asText()).contains(top.player().name(), String.valueOf(top.runs()));
        route("{\"tool\": \"GET_TOTAL_SIXES\"}");
        assertThat(ask("How many sixes have been hit?").path("answer").asText())
                .contains(" " + sum("count(*) filter (where bat_runs = 6)") + " six");
        route("{\"tool\": \"GET_OVER_SUMMARY\", \"over\": 5}");
        assertThat(ask("How many runs were scored in the fifth over?").path("answer").asText())
                .contains(" " + sum("sum(total_runs) filter (where over_number = 5)") + " run", "over 5");
        route("{\"tool\": \"GET_TOP_BOWLER\"}");
        int most = cards.getFirst().bowling().stream().mapToInt(InningsCard.Bowler::wickets).max().orElse(0);
        assertThat(ask("Who has the most wickets?").path("answer").asText()).contains(most == 0 ? "No bowler" : String.valueOf(most));
        route("{\"tool\": \"GET_REQUIRED_RUN_RATE\"}");
        assertThat(ask("required run rate?").path("answer").asText()).contains("no required run rate in the first innings");
    }

    @Test
    void requiredRateInTheChaseIsComputedFromStoredState() {
        finishMatch();
        while (!bowlRandom().inningsCompleted()) {
            // first innings
        }
        bowl(DeliveryOutcome.runs(1), DeliveryOutcome.runs(0));
        var s = snapshot().summary();
        route("{\"tool\": \"GET_REQUIRED_RUN_RATE\"}");
        assertThat(ask("What is the required rate?").path("answer").asText())
                .contains(String.format("%.2f", (s.target() - 1) * 6.0 / 118), (s.target() - 1) + " from 118 balls");
        route("{\"tool\": \"GET_CURRENT_PARTNERSHIP\"}");
        assertThat(ask("partnership?").path("answer").asText()).contains("added 1 run from 2 balls");
    }

    @Test
    void theModelCannotSmuggleInNumbersToolsOrText() {
        bowlSome();
        String refusal = "I can only answer questions supported by the recorded match data.";
        route("{\"tool\": \"GET_OVER_SUMMARY\", \"over\": 7}"); // the fan never said seven
        assertThat(ask("How many runs in that over?").path("answer").asText()).isEqualTo(refusal);
        route("{\"tool\": \"DROP_TABLE\", \"answer\": \"Kohli has 500\"}");
        assertThat(ask("Who is the top scorer?").path("answer").asText()).isEqualTo(refusal);
        route("Kohli has scored 500 runs!");
        assertThat(ask("Who is the top scorer?").path("answer").asText()).isEqualTo(refusal);
        route("{\"tool\": \"GET_CURRENT_SCORE\", \"answer\": \"India are 999/0\"}");
        assertThat(ask("score?").path("answer").asText()).doesNotContain("999");
        route("{\"tool\": \"GET_PLAYER_BATTING_STATS\", \"player\": \"Sachin Tendulkar\"}");
        assertThat(ask("How many has Sachin made?").path("answer").asText()).contains("could not find that player");
        route("{\"tool\": \"GET_PLAYER_BATTING_STATS\", \"player\": \"Yadav\"}");
        assertThat(ask("Yadav's score?").path("answer").asText()).contains("Which player do you mean");
    }

    @Test
    void rulesTakeOverWhenTheProviderFailsOrHangs() {
        bowlSome();
        JsonNode down = ask("What is the current score?");
        assertThat(down.path("resolvedBy").asText()).isEqualTo("RULES");
        assertThat(down.path("answer").asText()).contains("after");
        llm.reply = (s, u) -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "";
        };
        long started = System.nanoTime();
        assertThat(ask("Who will win?").path("answer").asText()).startsWith("I can only answer");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void commentaryRetriesThroughAnOutageAndIsWrittenOnce() {
        BallEvent ball = bowl(DeliveryOutcome.runs(4));
        assertThat(ball.commentarySource()).isEqualTo("TEMPLATE");
        Awaitility.await().atMost(SOON).until(() -> count(
                "select count(*) from ai_jobs where idempotency_key = ? and status = 'PENDING' and next_attempt_at > created_at + interval '2 seconds'",
                "COMMENTARY:demo:" + ball.seq()) == 1);
        assertThat(count("select attempt_count from ai_jobs where idempotency_key = ?", "COMMENTARY:demo:" + ball.seq())).isZero();
        assertThat(bowlRandom().seq()).isEqualTo(ball.seq() + 1); // the match does not wait for the provider

        llm.reply = this::groundedCommentary;
        jdbc.sql("update ai_jobs set next_attempt_at = now() where status = 'PENDING'").update();
        Awaitility.await().atMost(SOON).until(() -> count(
                "select count(*) from balls where seq = ? and commentary_status = 'GENERATED'", ball.seq()) == 1);
        assertThat(jdbc.sql("select commentary from balls where seq = ?").param(ball.seq()).query(String.class).single())
                .contains(ball.batsman().name().substring(ball.batsman().name().lastIndexOf(' ') + 1));
        assertThat(count("select count(*) from outbox_events where event_key = ?", "commentary:demo:" + ball.seq())).isEqualTo(1);
    }

    @Test
    void hallucinatedCommentaryIsNeverStored() {
        llm.reply = (s, u) -> commentary(u, "%s smashes a 145 km/h yorker through extra cover!");
        BallEvent ball = bowl(DeliveryOutcome.runs(4));
        Awaitility.await().atMost(Duration.ofSeconds(30)).until(() -> {
            jdbc.sql("update ai_jobs set next_attempt_at = now() where status = 'PENDING'").update();
            return count("select count(*) from balls where seq = ? and commentary_status = 'FAILED'", ball.seq()) == 1;
        });
        assertThat(jdbc.sql("select count(*) from balls where seq = ? and commentary is not null").param(ball.seq())
                .query(Long.class).single()).isZero();
    }

    @Test
    void anInningsGetsOneSummaryWithThreeServerWrittenHighlights() {
        finishMatch();
        llm.reply = (s, u) -> s.contains("summarise")
                ? "{\"summary\": " + quote(read(u).path("headline").asText()) + ", \"highlights\": [\"F1\", \"F3\", \"F4\"]}" : FakeLlm.DOWN.apply(s, u);
        while (!bowlRandom().inningsCompleted()) {
            // first innings
        }
        long inningsId = count("select min(id) from innings where cycle_id = (select current_cycle from matches where id = 'demo')");
        Awaitility.await().atMost(SOON).until(() -> count("select count(*) from innings_summaries where innings_id = ?", inningsId) == 1);
        JsonNode summary = call(HttpMethod.GET, "/api/matches/demo/summary", null, null).getBody().path("summaries").get(0);
        assertThat(summary.path("source").asText()).isEqualTo("AI");
        assertThat(summary.path("highlights")).hasSize(3);
        List<String> candidates = summaries.facts(inningsId).candidates();
        summary.path("highlights").forEach(h -> assertThat(candidates).contains(h.asText()));

        summaries.save(MATCH, inningsId, new Written("second attempt", List.of("a", "b", "c")), "AI");
        assertThat(count("select count(*) from innings_summaries where innings_id = ? and summary = 'second attempt'", inningsId)).isZero();
    }

    private String groundedCommentary(String system, String user) {
        if (!system.contains("commentary")) {
            return FakeLlm.DOWN.apply(system, user);
        }
        StringBuilder lines = new StringBuilder();
        read(user).path("balls").forEach(b -> {
            String name = b.path("batsman").asText();
            String text = b.path("isWicket").asBoolean() ? "OUT! " + name + " is dismissed."
                    : "WIDE".equals(b.path("extraType").asText()) ? "A wide to " + name + "."
                    : "NO_BALL".equals(b.path("extraType").asText()) ? "A no-ball to " + name + "." : "Here is " + name + ".";
            lines.append(lines.isEmpty() ? "" : ",").append("{\"id\":").append(b.path("id")).append(",\"text\":").append(quote(text)).append("}");
        });
        return "{\"lines\":[" + lines + "]}";
    }

    private String commentary(String user, String format) {
        StringBuilder lines = new StringBuilder();
        read(user).path("balls").forEach(b -> lines.append(lines.isEmpty() ? "" : ",").append("{\"id\":").append(b.path("id"))
                .append(",\"text\":").append(quote(format.formatted(b.path("batsman").asText()))).append("}"));
        return "{\"lines\":[" + lines + "]}";
    }

    private JsonNode read(String json) {
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String quote(String s) {
        return "\"" + s + "\"";
    }
}
