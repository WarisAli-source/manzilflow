package com.manzilflow.ondemand.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.ondemand.entity.GoSavedPlace;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoSavedPlaceRepository extends JpaRepository<GoSavedPlace, Long> {
    List<GoSavedPlace> findByCustomerIdOrderByLabelAsc(Long customerId);
    Optional<GoSavedPlace> findByCustomerIdAndLabelIgnoreCase(Long customerId, String label);
    long countByCustomerId(Long customerId);
}
