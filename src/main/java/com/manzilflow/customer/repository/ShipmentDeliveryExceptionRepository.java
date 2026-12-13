package com.manzilflow.customer.repository;

import com.manzilflow.customer.entity.ShipmentDeliveryException;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentDeliveryExceptionRepository
        extends JpaRepository<ShipmentDeliveryException, Long> {}
