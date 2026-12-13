package com.manzilflow.shipment.repository;

import java.util.List;

import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentAssignmentHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentAssignmentHistoryRepository
        extends JpaRepository<ShipmentAssignmentHistory, Long> {

    List<ShipmentAssignmentHistory> findAllByShipmentOrderByChangedAtDescIdDesc(
            Shipment shipment);
}
