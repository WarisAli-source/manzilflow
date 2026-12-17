package com.manzilflow.ondemand.repository;

import java.util.List;

import com.manzilflow.ondemand.entity.GoDriverSettlement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoDriverSettlementRepository extends JpaRepository<GoDriverSettlement, Long> {
    List<GoDriverSettlement> findByDriverIdOrderByIdDesc(Long driverId);
}
