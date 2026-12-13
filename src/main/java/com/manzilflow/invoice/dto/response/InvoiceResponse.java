package com.manzilflow.invoice.dto.response;


import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.time.LocalDate;

public record InvoiceResponse(
        Long id,
        String invoiceNumber,
        Long shipmentId,
        String shipmentNumber,
        LocalDate invoiceDate,
        LocalDate dueDate,
        int paymentTermsDays,
        String currencyCode,
        BigDecimal amount,
        BigDecimal tax,
        BigDecimal taxRate,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal balanceDue,
        PaymentStatus paymentStatus,
        Instant createdAt
) {
    public static InvoiceResponse from(Invoice invoice) {
        return from(invoice, BigDecimal.ZERO);
    }

    public static InvoiceResponse from(Invoice invoice, BigDecimal paidAmount) {
        BigDecimal balanceDue = invoice.getTotalAmount().subtract(paidAmount);
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getInvoiceNumber(),
                invoice.getShipment().getId(),
                invoice.getShipment().getShipmentNumber(),
                invoice.getInvoiceDate(),
                invoice.getDueDate(),
                invoice.getPaymentTermsDays(),
                invoice.getCurrencyCode(),
                invoice.getAmount(),
                invoice.getTax(),
                invoice.getTaxRate(),
                invoice.getTotalAmount(),
                paidAmount,
                balanceDue.max(BigDecimal.ZERO),
                invoice.getPaymentStatus(),
                invoice.getCreatedAt()
        );
    }
}
