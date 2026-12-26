package com.sahilkumar.krikbuzz.feed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahilkumar.krikbuzz.common.Exceptions.DependencyUnavailableException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!simulator-test")
class CricketDataClient {
    record Response(JsonNode data, int used, int limit) {}

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper mapper;
    private final String key;

    CricketDataClient(ObjectMapper mapper, @Value("${CRICKET_DATA_API_KEY:}") String key) {
        this.mapper = mapper;
        this.key = key.strip();
    }

    boolean configured() {
        return !key.isBlank();
    }

    Response fetch(String endpoint, String matchId) {
        String url = "https://api.cricapi.com/v1/" + endpoint + "?apikey=" + URLEncoder.encode(key, StandardCharsets.UTF_8);
        if (matchId != null) url += "&id=" + URLEncoder.encode(matchId, StandardCharsets.UTF_8);
        // Keep the query string out of access logs, telemetry and errors.
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(9)).GET().build();
            HttpResponse<String> result = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (result.statusCode() == 200) {
                JsonNode root = mapper.readTree(result.body());
                JsonNode info = root.path("info");
                if ("success".equals(root.path("status").asText()) && root.hasNonNull("data")
                        && !root.get("data").toString().contains(key)) {
                    return new Response(root.get("data"), info.path("hitsToday").asInt(0),
                            info.path("hitsLimit").asInt(100));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException ignored) {
            // The request URI or the response body can contain the key.
        }
        throw new DependencyUnavailableException("CricketData could not supply this update. Please try again later.");
    }
}
