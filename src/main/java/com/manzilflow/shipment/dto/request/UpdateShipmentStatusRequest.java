package com.manzilflow.shipment.dto.request;


import com.manzilflow.shipment.entity.ShipmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateShipmentStatusRequest(
        @NotNull ShipmentStatus status,
        @Size(max = 2000) String remarks,
        @Size(max = 6) String deliveryOtp
) {}
