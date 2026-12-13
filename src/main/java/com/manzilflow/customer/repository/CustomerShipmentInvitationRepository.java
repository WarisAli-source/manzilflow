package com.manzilflow.customer.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.CustomerShipmentInvitation;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface CustomerShipmentInvitationRepository
        extends JpaRepository<CustomerShipmentInvitation, Long> {
    List<CustomerShipmentInvitation> findAllByShipmentAndUsedAtIsNullAndRevokedAtIsNull(
            Shipment shipment);
    Optional<CustomerShipmentInvitation> findByTokenHashAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfter(
            String tokenHash, Instant now);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from CustomerShipmentInvitation i
            where i.tokenHash = :tokenHash and i.usedAt is null
              and i.revokedAt is null and i.expiresAt > :now
            """)
    Optional<CustomerShipmentInvitation> findValidForUpdate(
            @Param("tokenHash") String tokenHash, @Param("now") Instant now);
}
