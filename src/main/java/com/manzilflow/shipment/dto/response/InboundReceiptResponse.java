package com.manzilflow.shipment.dto.response;

import java.time.Instant;

import com.manzilflow.shipment.entity.InboundItemCondition;
import com.manzilflow.shipment.entity.InboundReceipt;

public record InboundReceiptResponse(
        Long id,
        String senderName,
        String senderPhone,
        String trackingNumber,
        String description,
        InboundItemCondition itemCondition,
        String notes,
        Long receivedByUserId,
        Instant receivedAt
) {
    public static InboundReceiptResponse from(InboundReceipt receipt) {
        return new InboundReceiptResponse(
                receipt.getId(),
                receipt.getSenderName(),
                receipt.getSenderPhone(),
                receipt.getTrackingNumber(),
                receipt.getDescription(),
                receipt.getItemCondition(),
                receipt.getNotes(),
                receipt.getReceivedBy().getId(),
                receipt.getReceivedAt());
    }
}
