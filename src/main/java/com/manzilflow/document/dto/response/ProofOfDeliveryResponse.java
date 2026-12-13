package com.manzilflow.document.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.document.entity.ProofOfDelivery;

public record ProofOfDeliveryResponse(
        Long shipmentId,
        Long deliveryDocumentId,
        Long signatureDocumentId,
        String recipientName,
        Instant deliveredAt,
        BigDecimal latitude,
        BigDecimal longitude,
        Long capturedByUserId
) {
    public static ProofOfDeliveryResponse from(ProofOfDelivery proof) {
        return new ProofOfDeliveryResponse(
                proof.getShipment().getId(),
                proof.getDeliveryDocument().getId(),
                proof.getSignatureDocument() == null ? null : proof.getSignatureDocument().getId(),
                proof.getRecipientName(),
                proof.getDeliveredAt(),
                proof.getLatitude(),
                proof.getLongitude(),
                proof.getCapturedBy().getId());
    }
}
