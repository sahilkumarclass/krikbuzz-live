package com.sahilkumar.krikbuzz.auth.dto;

import com.sahilkumar.krikbuzz.user.entity.User;

public record UserResponse(String id, String name, String email, String role, boolean emailVerified) {

    public static UserResponse of(User u) {
        return new UserResponse(u.getId().toString(), u.getName(), u.getEmail(), u.getRole().name(),
                u.getEmailVerifiedAt() != null);
    }
}
