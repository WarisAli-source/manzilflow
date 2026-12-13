package com.manzilflow.customer.repository;

import java.util.Optional;

import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerPhoneVerification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerPhoneVerificationRepository
        extends JpaRepository<CustomerPhoneVerification, Long> {
    Optional<CustomerPhoneVerification> findByCustomer(Customer customer);
    void deleteByCustomer(Customer customer);
}
