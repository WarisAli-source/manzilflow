package com.manzilflow.shipment.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ShipmentNotificationScheduler {

    private final ShipmentRepository shipmentRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ShipmentNotificationScheduler(ShipmentRepository shipmentRepository,
                                         ApplicationEventPublisher eventPublisher) {
        this.shipmentRepository = shipmentRepository;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(cron = "0 15 8 * * *", zone = "UTC")
    @Transactional(readOnly = true)
    public void notifyDelayedShipments() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        shipmentRepository.findAllByEstimatedDeliveryDateBeforeAndStatusNotIn(today,
                        List.of(ShipmentStatus.DELIVERED, ShipmentStatus.CANCELLED))
                .forEach(shipment -> eventPublisher.publishEvent(new NotificationRequestedEvent(
                        "shipment-delayed-" + shipment.getId() + "-" + today,
                        shipment.getCustomerEmail(),
                        shipment.getCustomerPhone(),
                        "Shipment delivery delayed",
                        "Shipment " + shipment.getShipmentNumber()
                                + " is delayed. Please contact the carrier for an update.",
                        "SHIPMENT",
                        shipment.getId())));
    }
}
