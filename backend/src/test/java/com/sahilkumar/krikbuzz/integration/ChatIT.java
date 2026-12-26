package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

class ChatIT extends IntegrationTest {

    private static final String SAFE = "{\"allowed\": true, \"category\": \"SAFE\", \"reason\": \"ok\"}";

    private ResponseEntity<JsonNode> post(Fan fan, String text) {
        return call(HttpMethod.POST, "/api/matches/demo/chat", fan.token(), Map.of("text", text));
    }

    private long stored(Fan fan) {
        return count("select count(*) from chat_messages where user_id = ?", fan.id());
    }

    @Test
    void theSixthMessageInTenSecondsIsRefusedEvenWhenSentTogether() throws Exception {
        llm.reply = (s, u) -> SAFE;
        Fan fan = fan();
        List<Integer> statuses = new ArrayList<>(race(9, () -> post(fan, "What a shot!").getStatusCode().value()));
        assertThat(statuses.stream().filter(s -> s == 201)).hasSize(5);
        assertThat(statuses.stream().filter(s -> s == 429)).hasSize(4);
        assertThat(post(fan, "one more").getHeaders().getFirst("Retry-After")).isNotNull();
        assertThat(stored(fan)).isEqualTo(5);
        assertThat(post(fan(), "a different fan").getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void abuseIsRejectedAndNeitherStoredNorBroadcast() {
        Fan fan = fan();
        llm.reply = (s, u) -> "{\"allowed\": false, \"category\": \"HARASSMENT\", \"reason\": \"insult\"}";
        long events = count("select count(*) from outbox_events where event_type = 'CHAT'");
        assertThat(post(fan, "you people are the worst").getStatusCode().value()).isEqualTo(422);
        llm.reply = (s, u) -> SAFE; // the local filter must catch this one even if the model is fooled
        assertThat(post(fan, "tu chutiya hai").getStatusCode().value()).isEqualTo(422);
        assertThat(stored(fan)).isZero();
        assertThat(count("select count(*) from outbox_events where event_type = 'CHAT'")).isEqualTo(events);
    }

    @Test
    void nothingIsPublishedUncheckedWhenModerationFails() {
        Fan fan = fan();
        assertThat(post(fan, "hello").getStatusCode().value()).isEqualTo(503);
        llm.reply = (s, u) -> "Sure! That looks fine to me.";
        assertThat(post(fan, "hello").getStatusCode().value()).isEqualTo(503);
        llm.reply = (s, u) -> "{\"allowed\": true, \"category\": \"HATE\"}";
        assertThat(post(fan, "hello").getStatusCode().value()).isEqualTo(422);
        assertThat(stored(fan)).isZero();
    }

    @Test
    void inputIsNormalisedAndHistoryPages() {
        llm.reply = (s, u) -> SAFE;
        Fan fan = fan();
        assertThat(post(fan, "   ").getStatusCode().value()).isEqualTo(400);
        assertThat(post(fan, "x".repeat(281)).getStatusCode().value()).isEqualTo(400);
        assertThat(post(fan, "  so \n\n  good \u200B ").getBody().path("text").asText()).isEqualTo("so good");
        // Markup is stored as typed and escaped by the client; the API never returns HTML.
        String markup = "<img src=x onerror=alert(1)>";
        long id = post(fan, markup).getBody().path("id").asLong();
        JsonNode latest = call(HttpMethod.GET, "/api/matches/demo/chat?limit=1", null, null).getBody().path("messages");
        assertThat(latest).hasSize(1);
        assertThat(latest.get(0).path("text").asText()).isEqualTo(markup);
        JsonNode older = call(HttpMethod.GET, "/api/matches/demo/chat?limit=1&before=" + id, null, null).getBody().path("messages");
        assertThat(older.get(0).path("text").asText()).isEqualTo("so good");
    }
}
