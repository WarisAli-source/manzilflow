package com.manzilflow.customer.dto.response;

import java.time.Instant;

public record ShipmentInvitationIssueResponse(
        boolean linkedAutomatically,
        Instant expiresAt
) {}
