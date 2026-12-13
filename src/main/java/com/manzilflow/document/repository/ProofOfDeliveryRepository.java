package com.manzilflow.document.repository;

import java.util.Optional;

import com.manzilflow.document.entity.ProofOfDelivery;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProofOfDeliveryRepository extends JpaRepository<ProofOfDelivery, Long> {

    Optional<ProofOfDelivery> findByShipment(Shipment shipment);

    boolean existsByShipment(Shipment shipment);
}
