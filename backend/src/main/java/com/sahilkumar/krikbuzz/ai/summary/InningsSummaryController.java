package com.sahilkumar.krikbuzz.ai.summary;

import com.sahilkumar.krikbuzz.ai.summary.InningsSummaryService.InningsSummaryResponse;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@Profile("simulator-test")
@RestController
@RequiredArgsConstructor
public class InningsSummaryController {

    private final InningsSummaryService summaries;

    @GetMapping("/api/matches/{id}/summary")
    Map<String, List<InningsSummaryResponse>> summary(@PathVariable String id) {
        return Map.of("summaries", summaries.recent(id));
    }
}
