package com.manzilflow.customer.repository;

import java.util.List;

import com.manzilflow.customer.entity.CustomerShipmentInvitationEvent;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerShipmentInvitationEventRepository
        extends JpaRepository<CustomerShipmentInvitationEvent, Long> {
    List<CustomerShipmentInvitationEvent> findAllByShipmentOrderByOccurredAtDescIdDesc(
            Shipment shipment);
}
