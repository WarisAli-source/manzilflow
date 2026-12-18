package com.manzilflow.ondemand.repository;

import java.util.Optional;

import com.manzilflow.ondemand.entity.GoOrderProof;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoOrderProofRepository extends JpaRepository<GoOrderProof, Long> {
    Optional<GoOrderProof> findByOrderId(Long orderId);
    boolean existsByOrderId(Long orderId);
}
