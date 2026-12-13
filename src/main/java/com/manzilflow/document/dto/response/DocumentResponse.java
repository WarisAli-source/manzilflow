package com.manzilflow.document.dto.response;


import com.manzilflow.document.entity.Document;
import com.manzilflow.document.entity.DocumentType;
import java.time.Instant;

public record DocumentResponse(
        Long id,
        Long shipmentId,
        String shipmentNumber,
        DocumentType documentType,
        String originalFileName,
        String contentType,
        long fileSize,
        String uploadedBy,
        Instant uploadedAt
) {
    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getShipment().getId(),
                document.getShipment().getShipmentNumber(),
                document.getDocumentType(),
                document.getOriginalFileName(),
                document.getContentType(),
                document.getFileSize(),
                document.getCreatedBy(),
                document.getCreatedAt()
        );
    }
}
