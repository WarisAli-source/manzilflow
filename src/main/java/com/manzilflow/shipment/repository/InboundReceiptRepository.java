package com.manzilflow.shipment.repository;

import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.shipment.entity.InboundReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InboundReceiptRepository extends JpaRepository<InboundReceipt, Long> {
    List<InboundReceipt> findAllByCompanyOrderByReceivedAtDesc(Company company);
}
