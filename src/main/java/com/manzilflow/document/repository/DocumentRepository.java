package com.manzilflow.document.repository;


import com.manzilflow.document.entity.Document;
import com.manzilflow.document.entity.DocumentType;
import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<Document, Long> {
    List<Document> findAllByShipmentOrderByCreatedAtDesc(Shipment shipment);
    Optional<Document> findByIdAndCompany(Long id, Company company);
    Optional<Document> findByIdAndShipmentAndCompanyAndDocumentType(
            Long id, Shipment shipment, Company company, DocumentType documentType);
    boolean existsByShipmentAndDocumentType(Shipment shipment, DocumentType documentType);
}
