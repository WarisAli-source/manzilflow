package com.manzilflow.driver.dto.response;


import com.manzilflow.driver.entity.Driver;
import java.time.LocalDate;

public record DriverResponse(
        Long id,
        String driverCode,
        String firstName,
        String lastName,
        String phoneNumber,
        String licenseNumber,
        LocalDate licenseExpiryDate,
        boolean active
) {
    public static DriverResponse from(Driver driver) {
        return new DriverResponse(
                driver.getId(),
                driver.getDriverCode(),
                driver.getFirstName(),
                driver.getLastName(),
                driver.getPhoneNumber(),
                driver.getLicenseNumber(),
                driver.getLicenseExpiryDate(),
                driver.isActive()
        );
    }
}
