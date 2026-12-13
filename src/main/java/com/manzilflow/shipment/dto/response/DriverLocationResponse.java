package com.manzilflow.shipment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.shipment.entity.DriverLocation;

public record DriverLocationResponse(
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal accuracyMeters,
        Instant recordedAt,
        Instant estimatedArrivalAt
) {
    public static DriverLocationResponse from(DriverLocation location) {
        return new DriverLocationResponse(location.getLatitude(), location.getLongitude(),
                location.getAccuracyMeters(), location.getRecordedAt(),
                location.getEstimatedArrivalAt());
    }
}
