package com.manzilflow.dispatch.dto.response;

import java.time.LocalDate;
import java.util.List;

public record DispatchAvailabilityResponse(
        List<DriverAvailability> drivers,
        List<VehicleAvailability> vehicles
) {
    public record DriverAvailability(
            Long id,
            String name,
            boolean available,
            LocalDate licenseExpiryDate,
            String expiryAlert
    ) {}

    public record VehicleAvailability(
            Long id,
            String vehicleNumber,
            boolean available,
            LocalDate insuranceExpiryDate,
            String expiryAlert
    ) {}
}
