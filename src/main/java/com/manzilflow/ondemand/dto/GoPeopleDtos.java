package com.manzilflow.ondemand.dto;

import java.math.BigDecimal;
import java.time.Instant;

public final class GoPeopleDtos {

    private GoPeopleDtos() {}

    public record CustomerRow(Long id, String phoneNumber, String email, String name, boolean active,
                              int orders, int delivered, BigDecimal spent, Instant joinedAt) {}

    public record OrderRow(Long id, String status, String vehicleType, String pickupAddress, String dropAddress,
                           BigDecimal fare, String driverName, Integer rating, Instant createdAt, Instant deliveredAt) {}

    public record DriverActivity(int trips, int delivered, int cancelled, BigDecimal earnings,
                                 Double averageRating, int ratings, Instant lastTripAt, java.util.List<OrderRow> recent,
                                 BigDecimal commission, BigDecimal settled, BigDecimal due,
                                 java.util.List<com.manzilflow.ondemand.dto.GoDtos.SettlementRow> settlements) {}

    public record SettlementRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.DecimalMin("0.01") BigDecimal amount,
                                    @jakarta.validation.constraints.Size(max = 100) String reference,
                                    @jakarta.validation.constraints.Size(max = 300) String note) {}
}
