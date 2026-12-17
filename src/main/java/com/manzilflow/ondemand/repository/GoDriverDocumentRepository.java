package com.manzilflow.ondemand.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.ondemand.entity.GoDriverDocument;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoDriverDocumentRepository extends JpaRepository<GoDriverDocument, Long> {
    List<GoDriverDocument> findByApplicationId(Long applicationId);
    Optional<GoDriverDocument> findByApplicationIdAndDocType(Long applicationId, String docType);
}
