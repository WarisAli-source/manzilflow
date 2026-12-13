package com.manzilflow.shipment.dto.request;

import com.manzilflow.shipment.entity.InboundItemCondition;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInboundReceiptRequest(
        @NotBlank @Size(max = 255) String senderName,
        @Size(max = 50) String senderPhone,
        @Size(max = 100) String trackingNumber,
        @NotBlank @Size(max = 2000) String description,
        @NotNull InboundItemCondition itemCondition,
        @Size(max = 2000) String notes
) {}
