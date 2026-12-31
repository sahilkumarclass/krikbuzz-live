package com.sahilkumar.krikbuzz.auth.dto;

import java.util.UUID;

public record VerificationRequired(UUID verificationId, String email, int expiresInSeconds, int resendAfterSeconds)
        implements LoginResult {
}
