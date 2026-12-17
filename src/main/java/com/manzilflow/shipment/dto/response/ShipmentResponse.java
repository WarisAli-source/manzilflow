package com.manzilflow.shipment.dto.response;


import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.entity.ShipmentStatusHistory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ShipmentResponse(
        Long id,
        String shipmentNumber,
        String publicTrackingToken,
        String customerName,
        String customerPhone,
        String customerEmail,
        String pickupAddress,
        String deliveryAddress,
        BigDecimal weight,
        String description,
        LocalDate estimatedDeliveryDate,
        ShipmentStatus status,
        Long assignedDriverId,
        String assignedDriverName,
        Long assignedVehicleId,
        String assignedVehicleNumber,
        Instant createdAt,
        List<ShipmentStatusHistoryResponse> timeline
) {
    public static ShipmentResponse from(Shipment shipment,
                                       List<ShipmentStatusHistory> history) {
        return new ShipmentResponse(
                shipment.getId(),
                shipment.getShipmentNumber(),
                shipment.getPublicTrackingToken(),
                shipment.getCustomerName(),
                shipment.getCustomerPhone(),
                shipment.getCustomerEmail(),
                shipment.getPickupAddress(),
                shipment.getDeliveryAddress(),
                shipment.getWeight(),
                shipment.getDescription(),
                shipment.getEstimatedDeliveryDate(),
                shipment.getStatus(),
                shipment.getAssignedDriver() == null ? null : shipment.getAssignedDriver().getId(),
                shipment.getAssignedDriver() == null ? null
                        : shipment.getAssignedDriver().getFirstName() + " "
                        + shipment.getAssignedDriver().getLastName(),
                shipment.getAssignedVehicle() == null ? null
                        : shipment.getAssignedVehicle().getId(),
                shipment.getAssignedVehicle() == null ? null
                        : shipment.getAssignedVehicle().getVehicleNumber(),
                shipment.getCreatedAt(),
                history.stream().map(ShipmentStatusHistoryResponse::from).toList()
        );
    }
}
