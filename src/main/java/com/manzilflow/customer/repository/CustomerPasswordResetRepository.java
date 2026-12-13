package com.manzilflow.customer.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.List;

import com.manzilflow.customer.entity.CustomerPasswordReset;
import com.manzilflow.customer.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface CustomerPasswordResetRepository
        extends JpaRepository<CustomerPasswordReset, Long> {
    Optional<CustomerPasswordReset> findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(
            String tokenHash, Instant now);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from CustomerPasswordReset r
            where r.tokenHash = :tokenHash and r.usedAt is null and r.expiresAt > :now
            """)
    Optional<CustomerPasswordReset> findValidForUpdate(
            @Param("tokenHash") String tokenHash, @Param("now") Instant now);
    long countByCustomerAndCreatedAtAfter(Customer customer, Instant createdAt);
    List<CustomerPasswordReset> findAllByCustomerAndUsedAtIsNull(Customer customer);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from CustomerPasswordReset r
            where r.customer = :customer and r.usedAt is null and r.expiresAt > :now
            order by r.createdAt desc
            """)
    List<CustomerPasswordReset> findActiveForCustomer(
            @Param("customer") Customer customer, @Param("now") Instant now,
            org.springframework.data.domain.Pageable pageable);
}
