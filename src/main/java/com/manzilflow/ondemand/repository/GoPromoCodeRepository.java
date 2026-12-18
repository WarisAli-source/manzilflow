package com.manzilflow.ondemand.repository;

import java.util.Optional;

import com.manzilflow.ondemand.entity.GoPromoCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GoPromoCodeRepository extends JpaRepository<GoPromoCode, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GoPromoCode p where upper(p.code) = upper(:code)")
    Optional<GoPromoCode> findByCodeForUpdate(@Param("code") String code);

    @Query("select p from GoPromoCode p where upper(p.code) = upper(:code)")
    Optional<GoPromoCode> findByCode(@Param("code") String code);

    boolean existsByCodeIgnoreCase(String code);
}
