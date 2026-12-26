package com.sahilkumar.krikbuzz.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ResendVerificationRequest(@NotBlank @Email @Size(max = 254) String email,
                                         @NotNull UUID verificationId) {
}
