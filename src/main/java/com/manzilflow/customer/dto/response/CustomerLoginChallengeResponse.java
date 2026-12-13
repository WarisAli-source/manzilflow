package com.manzilflow.customer.dto.response;

import java.time.Instant;

public record CustomerLoginChallengeResponse(String phoneNumber, Instant expiresAt) {}
