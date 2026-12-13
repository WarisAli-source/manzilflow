package com.manzilflow.customer.repository;

import java.util.Collection;
import java.util.List;

import com.manzilflow.customer.entity.CustomerConcernHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerConcernHistoryRepository
        extends JpaRepository<CustomerConcernHistory, Long> {
    List<CustomerConcernHistory> findAllByConcern_IdInOrderByOccurredAtAscIdAsc(
            Collection<Long> concernIds);
}
