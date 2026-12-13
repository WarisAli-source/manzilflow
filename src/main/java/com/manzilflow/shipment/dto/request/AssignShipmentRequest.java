package com.manzilflow.shipment.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssignShipmentRequest(
        @NotNull Long driverId,
        @NotNull Long vehicleId,
        @Size(max = 2000) String remarks
) {}
