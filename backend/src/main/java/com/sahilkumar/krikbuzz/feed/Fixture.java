package com.sahilkumar.krikbuzz.feed;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Scores are strings: a Test can have multiple innings, declarations and follow-ons. */
public record Fixture(String id, String series, String format, String status, String statusText,
                      Instant startsAt, Team teamA, Team teamB) {
    private static final Pattern TEAM = Pattern.compile("^(.+?)\\s*\\[([^]]+)]$");
    private static final Pattern TEST = Pattern.compile("(?i)\\b(test|day \\d+)\\b");

    public record Team(String name, String shortName, String score, String image) {}

    static Optional<Fixture> from(JsonNode row) {
        try {
            String id = row.path("id").asText("");
            if (!UUID.fromString(id).toString().equalsIgnoreCase(id)) return Optional.empty();
            String time = row.path("dateTimeGMT").asText("");
            Instant start = Instant.parse(time.endsWith("Z") ? time : time + "Z");
            String state = switch (row.path("ms").asText("")) {
                case "live" -> "LIVE";
                case "fixture" -> "SCHEDULED";
                case "result" -> "COMPLETED";
                default -> "";
            };
            String status = row.path("status").asText("");
            String series = row.path("series").asText("");
            String format = row.path("matchType").asText("").toUpperCase(Locale.ROOT);
            if (format.isBlank() && TEST.matcher(series + " " + status).find()) format = "TEST";
            Team a = team(row, "t1"), b = team(row, "t2");
            if (state.isEmpty() || a.name().isBlank() || b.name().isBlank()) return Optional.empty();
            return Optional.of(new Fixture(id, series, format, state, status, start, a, b));
        } catch (IllegalArgumentException | DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    private static Team team(JsonNode row, String field) {
        String name = row.path(field).asText("").strip();
        Matcher m = TEAM.matcher(name);
        String abbreviation;
        if (m.matches()) {
            name = m.group(1).strip();
            abbreviation = m.group(2);
        } else {
            String[] words = name.split("\\s+");
            abbreviation = words.length == 1 ? name.substring(0, Math.min(name.length(), 3))
                    : java.util.Arrays.stream(words).limit(4).map(w -> w.substring(0, 1)).collect(Collectors.joining());
        }
        String image = row.path(field + "img").asText("");
        return new Team(name, abbreviation.toUpperCase(Locale.ROOT), row.path(field + "s").asText("").strip(),
                image.startsWith("https://g.cricapi.com/") ? image : null);
    }
}
