package com.manzilflow.invoice.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.manzilflow.invoice.entity.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PastOrPresent;

public record RecordPaymentRequest(
        @NotNull @DecimalMin(value = "0.0", inclusive = false)
        @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @NotNull @PastOrPresent LocalDate paymentDate,
        @NotNull PaymentMethod paymentMethod,
        @Size(max = 255) String reference
) {}
