package com.manzilflow.customer.repository;

import java.util.List;

import com.manzilflow.customer.entity.CustomerReturn;
import com.manzilflow.customer.entity.CustomerReturnStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerReturnStatusHistoryRepository
        extends JpaRepository<CustomerReturnStatusHistory, Long> {
    List<CustomerReturnStatusHistory> findAllByCustomerReturnOrderByChangedAtAscIdAsc(
            CustomerReturn customerReturn);
}
