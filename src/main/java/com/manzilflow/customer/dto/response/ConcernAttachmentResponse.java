package com.manzilflow.customer.dto.response;

import java.time.Instant;

import com.manzilflow.customer.entity.CustomerConcernAttachment;

public record ConcernAttachmentResponse(
        Long id,
        String originalFileName,
        String contentType,
        long fileSize,
        String uploadedByType,
        Instant uploadedAt
) {
    public static ConcernAttachmentResponse from(CustomerConcernAttachment attachment) {
        return new ConcernAttachmentResponse(attachment.getId(), attachment.getOriginalFileName(),
                attachment.getContentType(), attachment.getFileSize(),
                attachment.getUploadedByType().name(), attachment.getCreatedAt());
    }
}
