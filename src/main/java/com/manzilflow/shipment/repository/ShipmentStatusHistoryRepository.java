package com.manzilflow.shipment.repository;


import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatusHistory;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentStatusHistoryRepository
        extends JpaRepository<ShipmentStatusHistory, Long> {
    List<ShipmentStatusHistory> findAllByShipmentOrderByChangedAtAscIdAsc(Shipment shipment);
}
