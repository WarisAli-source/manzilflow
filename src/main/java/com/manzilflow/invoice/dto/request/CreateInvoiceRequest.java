package com.manzilflow.invoice.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

public record CreateInvoiceRequest(
        @NotNull Long shipmentId,
        @NotNull LocalDate invoiceDate,
        @NotNull @DecimalMin(value = "0.0", inclusive = false)
        @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @DecimalMin("0.0") @Digits(integer = 10, fraction = 2) BigDecimal tax,
        @DecimalMin("0.0") @Max(100) @Digits(integer = 3, fraction = 2) BigDecimal taxRate,
        @Pattern(regexp = "[A-Za-z]{3}") String currencyCode,
        LocalDate dueDate,
        @Min(0) @Max(365) Integer paymentTermsDays
) {
    public CreateInvoiceRequest(Long shipmentId, LocalDate invoiceDate,
                                BigDecimal amount, BigDecimal tax) {
        this(shipmentId, invoiceDate, amount, tax, null, null, null, null);
    }
}
