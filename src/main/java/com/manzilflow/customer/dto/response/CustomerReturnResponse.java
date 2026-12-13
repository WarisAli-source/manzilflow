package com.manzilflow.customer.dto.response;

import java.time.Instant;
import java.util.List;

import com.manzilflow.customer.entity.CustomerReturn;
import com.manzilflow.customer.entity.CustomerReturnReason;
import com.manzilflow.customer.entity.CustomerReturnStatus;

public record CustomerReturnResponse(
        Long id,
        Long shipmentId,
        String shipmentNumber,
        String customerName,
        String customerPhone,
        String returnPickupAddress,
        CustomerReturnReason reason,
        String description,
        CustomerReturnStatus status,
        String companyNote,
        Long assignedDriverId,
        String assignedDriverName,
        Long assignedVehicleId,
        String assignedVehicleNumber,
        String returnDestinationAddress,
        Instant createdAt,
        Instant updatedAt,
        Instant receivedAt,
        CustomerReturnLocationResponse latestLocation,
        List<CustomerReturnStatusHistoryResponse> timeline
) {
    public static CustomerReturnResponse from(
            CustomerReturn customerReturn,
            CustomerReturnLocationResponse latestLocation,
            List<CustomerReturnStatusHistoryResponse> timeline) {
        return new CustomerReturnResponse(
                customerReturn.getId(),
                customerReturn.getShipment().getId(),
                customerReturn.getShipment().getShipmentNumber(),
                customerReturn.getShipment().getCustomerName(),
                customerReturn.getShipment().getCustomerPhone(),
                customerReturn.getShipment().getDeliveryAddress(),
                customerReturn.getReason(),
                customerReturn.getDescription(),
                customerReturn.getStatus(),
                customerReturn.getCompanyNote(),
                customerReturn.getAssignedDriver() == null
                        ? null : customerReturn.getAssignedDriver().getId(),
                customerReturn.getAssignedDriver() == null
                        ? null : customerReturn.getAssignedDriver().getFirstName() + " "
                        + customerReturn.getAssignedDriver().getLastName(),
                customerReturn.getAssignedVehicle() == null
                        ? null : customerReturn.getAssignedVehicle().getId(),
                customerReturn.getAssignedVehicle() == null
                        ? null : customerReturn.getAssignedVehicle().getVehicleNumber(),
                customerReturn.getReturnDestinationAddress(),
                customerReturn.getCreatedAt(),
                customerReturn.getUpdatedAt(),
                customerReturn.getReceivedAt(),
                latestLocation,
                timeline);
    }
}
