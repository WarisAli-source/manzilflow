package com.manzilflow.customer.repository;

import java.util.Optional;

import com.manzilflow.customer.entity.ShipmentDeliveryOtp;
import com.manzilflow.shipment.entity.Shipment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShipmentDeliveryOtpRepository extends JpaRepository<ShipmentDeliveryOtp, Long> {
    Optional<ShipmentDeliveryOtp> findByShipment(Shipment shipment);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ShipmentDeliveryOtp o where o.shipment = :shipment")
    Optional<ShipmentDeliveryOtp> findByShipmentForUpdate(@Param("shipment") Shipment shipment);
}
