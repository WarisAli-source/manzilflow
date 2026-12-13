package com.manzilflow.customer.repository;

import com.manzilflow.customer.entity.ShipmentDeliveryOtpAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentDeliveryOtpAuditRepository
        extends JpaRepository<ShipmentDeliveryOtpAudit, Long> {}
