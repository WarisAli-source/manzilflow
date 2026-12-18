package com.manzilflow.ondemand.dto;

import java.time.Instant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class GoChatDtos {
    private GoChatDtos() {}
    public record SendMessageRequest(@NotBlank @Size(max = 1000) String message) {}
    public record MessageResponse(Long id, String senderType, Long senderId, String senderName, String message, Instant createdAt) {}
}