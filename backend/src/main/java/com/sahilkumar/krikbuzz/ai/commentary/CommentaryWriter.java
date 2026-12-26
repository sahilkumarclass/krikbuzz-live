package com.sahilkumar.krikbuzz.ai.commentary;

import com.sahilkumar.krikbuzz.ai.LlmGateway;
import com.sahilkumar.krikbuzz.ai.LlmGateway.UseCase;
import com.sahilkumar.krikbuzz.ai.LlmJson;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** One request for many balls. Each returned line is matched to its ball by id and checked against that ball only. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CommentaryWriter {

    static final String SYSTEM = """
            You write live cricket commentary. The user turn is JSON with "balls", a list of independent deliveries.
            For each delivery write exactly one line of at most 18 words, using only the fields of that delivery.

            Never add anything that is not in the fields: no shot type or direction, fielding position, pace, type of \
            delivery, crowd, weather, match situation, milestone or player statistic. Never mention other deliveries.
            Name the batsman or the bowler by surname. Mention no number other than the runs given.
            If isWicket is true, say the batsman is out and how (wicketType). If it is false, do not suggest a wicket.
            If extraType is WIDE the line must contain "wide". If it is NO_BALL the line must contain "no-ball". BYE and \
            LEG_BYE runs are not scored by the batsman.
            Vary the wording between lines.

            Example field values batsman Virat Kohli, bowler Pat Cummins, batRuns 4 -> "FOUR! Kohli collects four runs off Cummins."

            Reply with only this JSON object: {"lines": [{"id": <id>, "text": "<line>"}]}
            """;

    private final LlmGateway llm;
    private final LlmJson json;

    /** @return valid lines by ball id; balls whose line was missing or rejected are absent */
    public Map<Long, String> write(List<CommentaryFacts> balls) {
        String reply = llm.call(UseCase.COMMENTARY, SYSTEM, json.write(Map.of("balls", balls)), 60 + 60 * balls.size());
        Map<Long, CommentaryFacts> byId = balls.stream().collect(Collectors.toMap(CommentaryFacts::id, Function.identity()));
        Map<Long, String> accepted = new HashMap<>();
        for (JsonNode line : json.parse(reply).map(n -> n.path("lines")).orElseGet(com.fasterxml.jackson.databind.node.MissingNode::getInstance)) {
            CommentaryFacts facts = byId.get(line.path("id").asLong(-1));
            if (facts == null) {
                continue;
            }
            String text = line.path("text").asText("").strip();
            CommentaryValidator.problem(text, facts).ifPresentOrElse(
                    why -> log.info("Commentary rejected seq={} reason={}", facts.id(), why),
                    () -> accepted.putIfAbsent(facts.id(), text));
        }
        return accepted;
    }
}
