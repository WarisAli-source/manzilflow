package com.manzilflow.customer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.customer.entity.CustomerReturnLocation;

public record CustomerReturnLocationResponse(
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal accuracyMeters,
        Instant recordedAt,
        Instant estimatedArrivalAt
) {
    public static CustomerReturnLocationResponse from(CustomerReturnLocation location) {
        return new CustomerReturnLocationResponse(
                location.getLatitude(),
                location.getLongitude(),
                location.getAccuracyMeters(),
                location.getRecordedAt(),
                location.getEstimatedArrivalAt());
    }
}
