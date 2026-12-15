package com.manzilflow.platform.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.dto.response.DriverResponse;
import com.manzilflow.user.dto.response.UserResponse;
import com.manzilflow.vehicle.dto.response.VehicleResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class PlatformDtos {

    private static final String E164 = "\\+[1-9]\\d{7,14}";

    private PlatformDtos() {}

    public record OtpRequest(
            @NotBlank @Pattern(regexp = E164, message = "must use E.164 format")
            String phoneNumber) {}

    public record VerifyRequest(
            @NotBlank @Pattern(regexp = E164, message = "must use E.164 format")
            String phoneNumber,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "must be six digits") String code) {}

    public record Session(String accessToken, String phoneNumber, String role) {}

    public record StatusRequest(@NotNull Boolean active) {}

    public record CompanySummary(Long id, String name, String email, String phone,
                                 String gstNumber, String address, boolean active,
                                 Instant createdAt) {
        public static CompanySummary from(Company company) {
            return new CompanySummary(company.getId(), company.getName(), company.getEmail(),
                    company.getPhone(), company.getGstNumber(), company.getAddress(),
                    company.isActive(), company.getCreatedAt());
        }
    }

    public record PlanRequest(
            @NotBlank @Size(max = 30) String planName,
            @Min(1) Integer maxDrivers,
            @Min(1) Integer maxShipmentsPerMonth,
            @DecimalMin("0.0") java.math.BigDecimal monthlyPrice) {}

    public record CompanyOverview(Long id, String name, boolean active, String planName,
                                  java.math.BigDecimal monthlyPrice, Integer maxDrivers,
                                  Integer maxShipmentsPerMonth, long activeDrivers,
                                  long shipmentsLast30Days, long totalShipments,
                                  Instant lastShipmentAt, boolean dormant, String email,
                                  String phone, Instant createdAt, java.time.LocalDate paidUntil,
                                  long users, long vehicles) {}

    public record PlatformOverview(long companies, long activeCompanies, long dormantCompanies,
                                   long shipmentsLast30Days, java.math.BigDecimal monthlyRecurring,
                                   List<CompanyOverview> items) {}

    public record CompanyDetail(CompanySummary company, List<UserResponse> users,
                                List<DriverResponse> drivers, List<VehicleResponse> vehicles) {}
}
