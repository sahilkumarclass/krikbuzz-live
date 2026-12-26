package com.sahilkumar.krikbuzz.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;

/** A "role" sent by the caller has nowhere to bind and is ignored: public signup only ever creates fans. */
public record SignupRequest(
        @NotBlank(message = "Email is required.") @Email(message = "Enter a valid email address.") @Size(max = 254) String email,
        @NotBlank(message = "Password is required.")
        @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters.") String password,
        @NotBlank(message = "Name is required.") @Size(max = 60, message = "Name must be at most 60 characters.") String name) {

    /** BCrypt reads at most 72 bytes, which multi-byte characters can exceed within 72 characters. */
    @AssertTrue(message = "Password is too long.")
    boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
