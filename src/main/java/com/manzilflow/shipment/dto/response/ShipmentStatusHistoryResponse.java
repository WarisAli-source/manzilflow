package com.manzilflow.shipment.dto.response;


import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.entity.ShipmentStatusHistory;
import java.time.Instant;

public record ShipmentStatusHistoryResponse(
        ShipmentStatus oldStatus,
        ShipmentStatus newStatus,
        String remarks,
        Instant changedAt,
        Long actorUserId
) {
    public static ShipmentStatusHistoryResponse from(ShipmentStatusHistory history) {
        return new ShipmentStatusHistoryResponse(
                history.getOldStatus(),
                history.getNewStatus(),
                history.getRemarks(),
                history.getChangedAt(),
                history.getActor() == null ? null : history.getActor().getId()
        );
    }
}
