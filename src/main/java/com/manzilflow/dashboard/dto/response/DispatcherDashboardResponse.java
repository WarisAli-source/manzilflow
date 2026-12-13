package com.manzilflow.dashboard.dto.response;

public record DispatcherDashboardResponse(
        long todaysShipments,
        long assignedShipments,
        long inTransitShipments,
        long delayedDeliveries
) {}
