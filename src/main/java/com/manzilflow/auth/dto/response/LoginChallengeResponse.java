package com.manzilflow.auth.dto.response;

import java.time.Instant;

public record LoginChallengeResponse(String username, String role, Instant expiresAt) {}
