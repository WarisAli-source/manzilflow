package com.manzilflow.ondemand.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.ondemand.entity.GoDriverApplication;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoDriverApplicationRepository extends JpaRepository<GoDriverApplication, Long> {
    Optional<GoDriverApplication> findByEmailIgnoreCase(String email);
    Optional<GoDriverApplication> findByTokenHash(String tokenHash);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByPhoneNumber(String phoneNumber);
    List<GoDriverApplication> findAllByStatusOrderByIdDesc(GoDriverApplication.Status status);
    List<GoDriverApplication> findAllByOrderByIdDesc();
}
