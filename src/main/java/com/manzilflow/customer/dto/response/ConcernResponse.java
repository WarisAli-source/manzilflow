package com.manzilflow.customer.dto.response;

import java.time.Instant;
import java.util.List;

import com.manzilflow.customer.entity.CustomerConcern;

public record ConcernResponse(
        Long id,
        Long shipmentId,
        String shipmentNumber,
        String category,
        String description,
        String status,
        String companyResponse,
        Instant createdAt,
        Instant updatedAt,
        Instant respondedAt,
        List<ConcernTimelineEntry> timeline,
        List<ConcernAttachmentResponse> attachments
) {
    public static ConcernResponse from(CustomerConcern concern,
                                       List<ConcernTimelineEntry> timeline,
                                       List<ConcernAttachmentResponse> attachments) {
        return new ConcernResponse(concern.getId(), concern.getShipment().getId(),
                concern.getShipment().getShipmentNumber(), concern.getCategory().name(),
                concern.getDescription(), concern.getStatus().name(),
                concern.getCompanyResponse(), concern.getCreatedAt(),
                concern.getUpdatedAt(), concern.getRespondedAt(), timeline, attachments);
    }
}
