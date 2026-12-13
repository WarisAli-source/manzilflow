package com.manzilflow.customer.dto.response;

import java.time.Instant;

import com.manzilflow.shipment.entity.ShipmentStatusHistory;

public record CustomerShipmentTimelineItem(String status, Instant occurredAt) {
    public static CustomerShipmentTimelineItem from(ShipmentStatusHistory history) {
        return new CustomerShipmentTimelineItem(
                history.getNewStatus().name(), history.getChangedAt());
    }
}
