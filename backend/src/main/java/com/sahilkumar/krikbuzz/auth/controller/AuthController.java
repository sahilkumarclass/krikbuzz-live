package com.sahilkumar.krikbuzz.auth.controller;

import com.sahilkumar.krikbuzz.auth.dto.AuthResponse;
import com.sahilkumar.krikbuzz.auth.dto.LoginRequest;
import com.sahilkumar.krikbuzz.auth.dto.LoginResult;
import com.sahilkumar.krikbuzz.auth.dto.ResendVerificationRequest;
import com.sahilkumar.krikbuzz.auth.dto.SignupRequest;
import com.sahilkumar.krikbuzz.auth.dto.UserResponse;
import com.sahilkumar.krikbuzz.auth.dto.VerificationRequired;
import com.sahilkumar.krikbuzz.auth.dto.VerifyEmailRequest;
import com.sahilkumar.krikbuzz.auth.service.AuthService;
import com.sahilkumar.krikbuzz.auth.service.TokenRevocationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;
    private final TokenRevocationService revocations;

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VerificationRequired signup(@Valid @RequestBody SignupRequest req, HttpServletRequest http) {
        return auth.signup(req, http.getRemoteAddr());
    }

    @PostMapping("/verify-email")
    AuthResponse verify(@Valid @RequestBody VerifyEmailRequest req) {
        return auth.verify(req);
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VerificationRequired resend(@Valid @RequestBody ResendVerificationRequest req, HttpServletRequest http) {
        return auth.resend(req, http.getRemoteAddr());
    }

    @PostMapping("/login")
    ResponseEntity<LoginResult> login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        LoginResult result = auth.login(req, http.getRemoteAddr());
        return ResponseEntity.status(result instanceof VerificationRequired ? HttpStatus.ACCEPTED : HttpStatus.OK).body(result);
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearer")
    UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return auth.me(jwt.getSubject());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearer")
    void logout(@AuthenticationPrincipal Jwt jwt) {
        revocations.revoke(jwt.getId(), jwt.getExpiresAt());
    }
}
