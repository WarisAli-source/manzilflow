package com.manzilflow.shipment.entity;

public enum ShipmentStatus {
    CREATED,
    ASSIGNED,
    ACCEPTED,
    PICKED_UP,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED;

    /** Statuses in which a driver and vehicle are busy with a shipment. */
    public static final java.util.List<ShipmentStatus> ACTIVE = java.util.List.of(
            ASSIGNED, ACCEPTED, PICKED_UP, IN_TRANSIT, OUT_FOR_DELIVERY);
}
