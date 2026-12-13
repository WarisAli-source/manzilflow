package com.manzilflow.customer.dto.response;

import java.time.Instant;

public record VerificationPendingResponse(String phoneNumber, Instant expiresAt) {}
