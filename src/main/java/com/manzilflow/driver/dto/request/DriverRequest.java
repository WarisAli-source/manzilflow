package com.manzilflow.driver.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record DriverRequest(
        @NotBlank String driverCode,
        @NotBlank String firstName,
        @NotBlank String lastName,
        @NotBlank String phoneNumber,
        @NotBlank String licenseNumber,
        @NotNull LocalDate licenseExpiryDate
) {}
