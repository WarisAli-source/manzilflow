package com.manzilflow.platform.repository;

import com.manzilflow.platform.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPaymentRepository extends JpaRepository<SubscriptionPayment, Long> {
    java.util.List<SubscriptionPayment> findTop200ByOrderByPaidOnDescIdDesc();
    java.util.List<SubscriptionPayment> findAllByCompanyOrderByPaidOnDescIdDesc(com.manzilflow.company.entity.Company company);
}
