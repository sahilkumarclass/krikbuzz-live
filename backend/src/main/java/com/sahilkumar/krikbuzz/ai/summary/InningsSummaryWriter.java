package com.sahilkumar.krikbuzz.ai.summary;

import com.sahilkumar.krikbuzz.ai.LlmGateway;
import com.sahilkumar.krikbuzz.ai.LlmGateway.UseCase;
import com.sahilkumar.krikbuzz.ai.LlmJson;
import com.sahilkumar.krikbuzz.ai.Numbers;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InningsSummaryWriter {

    public record Written(String summary, List<String> highlights) {
    }

    private static final String SYSTEM = """
            You summarise a finished cricket innings. The user turn is JSON: "headline" and "facts", a map from id to a true statement.
            1. Write "summary": one or two sentences, at most 45 words, using only the headline and the facts. Do not add numbers, \
            players, records, milestones, reasons, opinions about the crowd or conditions, or anything about how runs were scored.
            2. Choose "highlights": the ids of the three most interesting facts, all different.
            Reply with only this JSON object: {"summary": "...", "highlights": ["F1", "F2", "F3"]}
            """;
    private static final Pattern INVENTED = Pattern.compile(
            "\\b(record|milestone|century|half-century|fifty|hundred|crowd|pitch|weather|highest ever|first time|career|debut|hat-?trick)\\b",
            Pattern.CASE_INSENSITIVE);

    private final LlmGateway llm;
    private final LlmJson json;

    /** @return empty when the reply fails validation; highlights are always the server's own sentences */
    public Optional<Written> write(InningsFacts facts) {
        Map<String, String> byId = new LinkedHashMap<>();
        for (String fact : facts.candidates()) {
            byId.put("F" + (byId.size() + 1), fact);
        }
        String reply = llm.call(UseCase.SUMMARY, SYSTEM, json.write(Map.of("headline", facts.headline(), "facts", byId)), 300);
        return json.parse(reply).flatMap(n -> validate(n, facts, byId));
    }

    static Optional<Written> validate(JsonNode reply, InningsFacts facts, Map<String, String> byId) {
        String summary = reply.path("summary").asText("").strip().replaceAll("\\s+", " ");
        Set<String> chosen = new LinkedHashSet<>();
        reply.path("highlights").forEach(h -> chosen.add(h.asText()));
        Set<Integer> known = Numbers.in(facts.headline() + " " + String.join(" ", facts.candidates()));
        boolean ok = !summary.isEmpty() && summary.length() <= 400 && !summary.contains("<")
                && !INVENTED.matcher(summary).find()
                && known.containsAll(Numbers.in(summary.replaceAll("(?i)\\bone\\b", "")))
                && chosen.size() == 3 && byId.keySet().containsAll(chosen);
        return ok ? Optional.of(new Written(summary, chosen.stream().map(byId::get).toList())) : Optional.empty();
    }

    /** Used when no provider is configured or every attempt failed. */
    public static Written template(InningsFacts facts) {
        return new Written(facts.headline(), facts.candidates().subList(0, 3));
    }
}
