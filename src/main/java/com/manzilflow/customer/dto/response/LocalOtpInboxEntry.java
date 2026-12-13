package com.manzilflow.customer.dto.response;

import java.time.Instant;

public record LocalOtpInboxEntry(
        Long id,
        String purpose,
        String recipient,
        String code,
        Instant issuedAt,
        Instant expiresAt,
        int attempts,
        int maxAttempts,
        int resendCount,
        String status,
        boolean valid
) {}
