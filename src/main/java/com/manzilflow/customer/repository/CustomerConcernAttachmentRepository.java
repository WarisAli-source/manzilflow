package com.manzilflow.customer.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.ConcernHistoryActorType;
import com.manzilflow.customer.entity.CustomerConcern;
import com.manzilflow.customer.entity.CustomerConcernAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerConcernAttachmentRepository
        extends JpaRepository<CustomerConcernAttachment, Long> {

    List<CustomerConcernAttachment> findAllByConcern_IdInOrderByCreatedAtAscIdAsc(
            Collection<Long> concernIds);

    Optional<CustomerConcernAttachment> findByIdAndConcern(Long id, CustomerConcern concern);

    long countByConcernAndUploadedByType(CustomerConcern concern, ConcernHistoryActorType type);
}
