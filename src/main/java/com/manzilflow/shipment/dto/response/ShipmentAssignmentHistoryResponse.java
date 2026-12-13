package com.manzilflow.shipment.dto.response;

import java.time.Instant;

import com.manzilflow.shipment.entity.ShipmentAssignmentHistory;

public record ShipmentAssignmentHistoryResponse(
        Long previousDriverId,
        Long newDriverId,
        Long previousVehicleId,
        Long newVehicleId,
        Long actorUserId,
        Instant changedAt
) {
    public static ShipmentAssignmentHistoryResponse from(ShipmentAssignmentHistory history) {
        return new ShipmentAssignmentHistoryResponse(
                history.getPreviousDriver() == null ? null : history.getPreviousDriver().getId(),
                history.getNewDriver() == null ? null : history.getNewDriver().getId(),
                history.getPreviousVehicle() == null ? null : history.getPreviousVehicle().getId(),
                history.getNewVehicle() == null ? null : history.getNewVehicle().getId(),
                history.getActor().getId(),
                history.getChangedAt());
    }
}
