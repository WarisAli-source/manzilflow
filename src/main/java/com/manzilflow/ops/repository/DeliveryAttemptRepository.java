package com.manzilflow.ops.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.ops.entity.DeliveryAttempt;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {
    long countByShipment(Shipment shipment);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from DeliveryAttempt a where a.id = :id")
    Optional<DeliveryAttempt> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select a from DeliveryAttempt a
            where a.shipment.company = :company and a.resolved = false
              and a.shipment.status in :statuses
            order by a.attemptedAt desc
            """)
    List<DeliveryAttempt> findOpen(@Param("company") Company company,
                                   @Param("statuses") Collection<ShipmentStatus> statuses);
}
