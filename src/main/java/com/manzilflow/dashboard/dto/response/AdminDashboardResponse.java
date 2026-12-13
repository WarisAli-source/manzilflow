package com.manzilflow.dashboard.dto.response;

import java.math.BigDecimal;

public record AdminDashboardResponse(
        long totalShipments,
        long activeShipments,
        long deliveredShipments,
        long cancelledShipments,
        long totalDrivers,
        long totalVehicles,
        BigDecimal totalRevenue,
        BigDecimal pendingPaymentAmount,
        long pendingPaymentCount
) {}
