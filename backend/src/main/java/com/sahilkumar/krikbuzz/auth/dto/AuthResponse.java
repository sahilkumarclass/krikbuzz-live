package com.sahilkumar.krikbuzz.auth.dto;

public record AuthResponse(String token, UserResponse user) implements LoginResult {
}
