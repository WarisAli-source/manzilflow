package com.manzilflow.dispatch.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.manzilflow.shipment.dto.response.DriverLocationResponse;
import com.manzilflow.shipment.entity.ShipmentStatus;

public record DispatchMapResponse(
        Instant generatedAt,
        List<ShipmentMapItem> shipments
) {
    public record ShipmentMapItem(
            Long shipmentId,
            String shipmentNumber,
            ShipmentStatus status,
            String pickupAddress,
            String deliveryAddress,
            Long assignedDriverId,
            String assignedDriverName,
            String assignedVehicleNumber,
            LocalDate estimatedDeliveryDate,
            boolean delayed,
            DriverLocationResponse latestLocation
    ) {}
}
