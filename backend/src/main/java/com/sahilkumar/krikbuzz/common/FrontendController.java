package com.sahilkumar.krikbuzz.common;

import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** React Router handles these URLs after a direct visit or a browser reload. */
@Controller
@ConditionalOnResource(resources = "classpath:/static/index.html")
class FrontendController {
    @GetMapping({"/match/{id}", "/match/{id}/scorecard", "/match/{id}/chat"})
    String matchPage() {
        return "forward:/index.html";
    }
}
