package com.sahilkumar.krikbuzz.common;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemController {

    @GetMapping("/api/health")
    Map<String, String> health() {
        return Map.of("status", "ok");
    }

    /** Lets clients estimate their clock offset before measuring delivery latency. */
    @GetMapping("/api/time")
    Map<String, Long> time() {
        return Map.of("epochMs", System.currentTimeMillis());
    }
}
