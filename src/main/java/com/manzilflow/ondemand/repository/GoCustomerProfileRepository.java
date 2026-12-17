package com.manzilflow.ondemand.repository;

import java.util.Optional;

import com.manzilflow.ondemand.entity.GoCustomerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoCustomerProfileRepository extends JpaRepository<GoCustomerProfile, Long> {
    Optional<GoCustomerProfile> findByCustomerId(Long customerId);
}
