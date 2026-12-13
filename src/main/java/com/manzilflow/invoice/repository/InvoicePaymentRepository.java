package com.manzilflow.invoice.repository;

import java.math.BigDecimal;
import java.util.List;

import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.entity.InvoicePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoicePaymentRepository extends JpaRepository<InvoicePayment, Long> {

    List<InvoicePayment> findAllByInvoiceOrderByPaymentDateAscIdAsc(Invoice invoice);

    @Query("select coalesce(sum(payment.amount), 0) from InvoicePayment payment "
            + "where payment.invoice = :invoice")
    BigDecimal sumAmountByInvoice(@Param("invoice") Invoice invoice);
}
