package com.manzilflow.shipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeliveryExceptionRequest(
        @NotBlank @Size(max = 1000) String reason,
        @Size(max = 2000) String remarks
) {}
