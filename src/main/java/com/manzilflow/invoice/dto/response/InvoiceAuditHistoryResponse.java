package com.manzilflow.invoice.dto.response;

import java.time.Instant;

import com.manzilflow.invoice.entity.InvoiceAuditHistory;

public record InvoiceAuditHistoryResponse(
        String action,
        String oldStatus,
        String newStatus,
        String details,
        Long actorUserId,
        Instant changedAt
) {
    public static InvoiceAuditHistoryResponse from(InvoiceAuditHistory history) {
        return new InvoiceAuditHistoryResponse(
                history.getAction(),
                history.getOldStatus(),
                history.getNewStatus(),
                history.getDetails(),
                history.getActor() == null ? null : history.getActor().getId(),
                history.getChangedAt());
    }
}
