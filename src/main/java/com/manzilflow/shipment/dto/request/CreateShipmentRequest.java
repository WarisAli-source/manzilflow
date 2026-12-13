package com.manzilflow.shipment.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;

public record CreateShipmentRequest(
        @NotBlank String customerName,
        @NotBlank @Pattern(regexp = "\\+[1-9]\\d{7,14}",
                message = "must use E.164 format") String customerPhone,
        @Email @Size(max = 320) String customerEmail,
        @NotBlank String pickupAddress,
        @NotBlank String deliveryAddress,
        @NotNull @DecimalMin(value = "0.0", inclusive = false) BigDecimal weight,
        @Size(max = 2000) String description,
        @Size(max = 2000) String remarks,
        LocalDate estimatedDeliveryDate
) {
    public CreateShipmentRequest(String customerName, String customerPhone, String pickupAddress,
                                 String deliveryAddress, BigDecimal weight, String description,
                                 String remarks, LocalDate estimatedDeliveryDate) {
        this(customerName, customerPhone, null, pickupAddress, deliveryAddress, weight,
                description, remarks, estimatedDeliveryDate);
    }
}
