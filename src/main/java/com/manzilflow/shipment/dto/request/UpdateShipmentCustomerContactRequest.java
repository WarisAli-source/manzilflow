package com.manzilflow.shipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record UpdateShipmentCustomerContactRequest(
        @NotBlank
        @Pattern(regexp = "\\+[1-9]\\d{7,14}", message = "must use E.164 format")
        String customerPhone
) {}
