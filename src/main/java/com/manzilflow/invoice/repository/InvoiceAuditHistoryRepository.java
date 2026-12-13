package com.manzilflow.invoice.repository;

import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.entity.InvoiceAuditHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceAuditHistoryRepository
        extends JpaRepository<InvoiceAuditHistory, Long> {
    List<InvoiceAuditHistory> findAllByInvoiceOrderByChangedAtDescIdDesc(Invoice invoice);
}
