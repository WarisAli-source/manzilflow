package com.manzilflow.customer.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.CustomerReturn;
import com.manzilflow.customer.entity.CustomerReturnLocation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerReturnLocationRepository
        extends JpaRepository<CustomerReturnLocation, Long> {
    List<CustomerReturnLocation> findTop100ByCustomerReturnOrderByRecordedAtDescIdDesc(
            CustomerReturn customerReturn);

    Optional<CustomerReturnLocation> findFirstByCustomerReturnOrderByRecordedAtDescIdDesc(
            CustomerReturn customerReturn);
}
