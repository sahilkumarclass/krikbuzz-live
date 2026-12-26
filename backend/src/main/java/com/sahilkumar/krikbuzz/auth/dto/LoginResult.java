package com.sahilkumar.krikbuzz.auth.dto;

/** A login either issues a session or requires mailbox ownership to be confirmed first. */
public sealed interface LoginResult permits AuthResponse, VerificationRequired {
}
