package com.manzilflow.shipment.dto.response;


import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.entity.ShipmentStatusHistory;
import java.time.Instant;
import java.util.List;

public record ShipmentTrackingResponse(
        String shipmentNumber,
        ShipmentStatus currentStatus,
        String pickupLocation,
        String deliveryLocation,
        List<TrackingEvent> timeline,
        DriverLocationResponse latestLocation,
        List<DriverLocationResponse> locationHistory,
        String companyName,
        String brandColor
) {
    public record TrackingEvent(
            ShipmentStatus status,
            Instant changedAt
    ) {}

    public static ShipmentTrackingResponse from(Shipment shipment,
                                               List<ShipmentStatusHistory> history,
                                               List<DriverLocationResponse> locations) {
        return from(shipment, history, locations, true);
    }

    /** Public tracking: shipment numbers are sequential and guessable, so
     *  street addresses are never included. */
    public static ShipmentTrackingResponse fromPublic(Shipment shipment,
                                                      List<ShipmentStatusHistory> history) {
        return from(shipment, history, List.of(), false);
    }

    private static ShipmentTrackingResponse from(Shipment shipment,
                                                 List<ShipmentStatusHistory> history,
                                                 List<DriverLocationResponse> locations,
                                                 boolean includeAddresses) {
        return new ShipmentTrackingResponse(
                shipment.getShipmentNumber(),
                shipment.getStatus(),
                includeAddresses ? shipment.getPickupAddress() : null,
                includeAddresses ? shipment.getDeliveryAddress() : null,
                history.stream()
                        .map(event -> new TrackingEvent(
                                event.getNewStatus(), event.getChangedAt()))
                        .toList(),
                locations.isEmpty() ? null : locations.getFirst(),
                locations,
                shipment.getCompany().getName(),
                shipment.getCompany().getBrandColor()
        );
    }
}
