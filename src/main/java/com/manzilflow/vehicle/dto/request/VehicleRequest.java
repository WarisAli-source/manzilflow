package com.manzilflow.vehicle.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record VehicleRequest(
        @NotBlank String vehicleNumber,
        @NotBlank String vehicleType,
        @NotNull @DecimalMin(value = "0.0", inclusive = false) BigDecimal capacity,
        @NotBlank String registrationNumber,
        @NotNull LocalDate insuranceExpiryDate
) {}
