package com.sahilkumar.krikbuzz.prediction.controller;

import com.sahilkumar.krikbuzz.prediction.dto.MyPredictions;
import com.sahilkumar.krikbuzz.prediction.dto.PredictionRequest;
import com.sahilkumar.krikbuzz.prediction.dto.PredictionResponse;
import com.sahilkumar.krikbuzz.prediction.service.PredictionService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Profile("simulator-test")
@RestController
@RequestMapping("/api/matches/{id}/predictions")
@SecurityRequirement(name = "bearer")
@RequiredArgsConstructor
public class PredictionController {

    private final PredictionService predictions;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PredictionResponse submit(@PathVariable String id, @AuthenticationPrincipal Jwt jwt,
                              @Valid @RequestBody PredictionRequest req) {
        return predictions.submit(id, UUID.fromString(jwt.getSubject()), req);
    }

    @GetMapping("/me")
    MyPredictions mine(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return predictions.mine(id, UUID.fromString(jwt.getSubject()));
    }
}
