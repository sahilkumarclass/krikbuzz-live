package com.sahilkumar.krikbuzz.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Only public fan signups use this password policy. Existing passwords can still be used to sign in. */
public record SignupRequest(
        @NotBlank(message = "Email is required.")
        @Email(message = "Enter a valid email address.")
        @Pattern(regexp = "^[^\\s@]+@(?:[A-Za-z0-9-]+\\.)+[A-Za-z]{2,63}$",
                message = "Enter a complete email address, including the domain.")
        @Size(max = 254) String email,
        @NotBlank(message = "Password is required.") String password,
        @NotBlank(message = "Name is required.") @Size(max = 60, message = "Name must be at most 60 characters.") String name) {

    @AssertTrue(message = "Use at least 15 characters for your password.")
    public boolean isPasswordLongEnough() {
        return password == null || password.codePointCount(0, password.length()) >= 15;
    }

    @AssertTrue(message = "Password exceeds the 72-byte limit. Try a shorter passphrase.")
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @AssertTrue(message = "Choose a less predictable password without your email or repeated patterns.")
    public boolean isPasswordHardToGuess() {
        if (password == null || password.length() > 72) return true;
        String value = password.toLowerCase(Locale.ROOT).strip();
        if (email != null && !email.isBlank() && value.contains(email.toLowerCase(Locale.ROOT))) return false;
        if (value.matches("(?s)(.{1,8})\\1+") || value.codePoints().distinct().limit(4).count() < 4) return false;
        String compact = value.replaceAll("[^a-z0-9]", "");
        return !compact.matches("(password|qwerty|letmein|iloveyou|welcome|admin|krikbuzz|passw0rd)[0-9]*")
                && !compact.matches("(1234567890?|0123456789|9876543210?){1,7}[0-9]*")
                && !"abcdefghijklmnopqrstuvwxyz".contains(value);
    }
}
