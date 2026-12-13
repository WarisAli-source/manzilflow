package com.manzilflow.invoice.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.invoice.entity.InvoicePayment;
import com.manzilflow.invoice.entity.PaymentMethod;

public record PaymentReceiptResponse(
        Long id,
        String receiptNumber,
        Long invoiceId,
        String invoiceNumber,
        BigDecimal amount,
        String currencyCode,
        LocalDate paymentDate,
        PaymentMethod paymentMethod,
        String reference,
        Long recordedByUserId,
        Instant recordedAt
) {
    public static PaymentReceiptResponse from(InvoicePayment payment) {
        return new PaymentReceiptResponse(
                payment.getId(),
                payment.getReceiptNumber(),
                payment.getInvoice().getId(),
                payment.getInvoice().getInvoiceNumber(),
                payment.getAmount(),
                payment.getInvoice().getCurrencyCode(),
                payment.getPaymentDate(),
                PaymentMethod.valueOf(payment.getPaymentMethod()),
                payment.getReference(),
                payment.getActor().getId(),
                payment.getCreatedAt());
    }
}
