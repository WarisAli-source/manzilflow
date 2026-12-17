package com.manzilflow.customer.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.manzilflow.shipment.entity.Shipment;

public record CustomerShipmentResponse(
        Long id,
        String shipmentNumber,
        String publicTrackingToken,
        String status,
        String pickupAddress,
        String deliveryAddress,
        LocalDate estimatedDeliveryDate,
        boolean deliveryConfirmed,
        String deliveryOtp,
        Instant deliveryOtpExpiresAt,
        List<CustomerShipmentTimelineItem> timeline
) {
    public static CustomerShipmentResponse from(
            Shipment shipment,
            List<CustomerShipmentTimelineItem> timeline,
            String deliveryOtp,
            Instant deliveryOtpExpiresAt) {
        return new CustomerShipmentResponse(
                shipment.getId(), shipment.getShipmentNumber(),
                shipment.getPublicTrackingToken(), shipment.getStatus().name(),
                shipment.getPickupAddress(), shipment.getDeliveryAddress(),
                shipment.getEstimatedDeliveryDate(), "DELIVERED".equals(shipment.getStatus().name()),
                deliveryOtp, deliveryOtpExpiresAt, timeline);
    }
}
