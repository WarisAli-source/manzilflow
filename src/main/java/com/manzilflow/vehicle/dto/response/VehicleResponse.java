package com.manzilflow.vehicle.dto.response;


import com.manzilflow.vehicle.entity.Vehicle;
import java.math.BigDecimal;
import java.time.LocalDate;

public record VehicleResponse(
        Long id,
        String vehicleNumber,
        String vehicleType,
        BigDecimal capacity,
        String registrationNumber,
        LocalDate insuranceExpiryDate,
        boolean active
) {
    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(
                vehicle.getId(),
                vehicle.getVehicleNumber(),
                vehicle.getVehicleType(),
                vehicle.getCapacity(),
                vehicle.getRegistrationNumber(),
                vehicle.getInsuranceExpiryDate(),
                vehicle.isActive()
        );
    }
}
