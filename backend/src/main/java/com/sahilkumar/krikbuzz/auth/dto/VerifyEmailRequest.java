package com.sahilkumar.krikbuzz.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record VerifyEmailRequest(@NotBlank @Email @Size(max = 254) String email,
                                 @NotNull UUID verificationId,
                                 @NotBlank @Pattern(regexp = "[0-9]{6}", message = "Enter the six-digit code.") String code) {
}
