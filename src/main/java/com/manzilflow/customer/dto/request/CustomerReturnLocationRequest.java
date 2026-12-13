package com.manzilflow.customer.dto.request;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record CustomerReturnLocationRequest(
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0")
        @Digits(integer = 3, fraction = 7)
        BigDecimal latitude,
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0")
        @Digits(integer = 3, fraction = 7)
        BigDecimal longitude,
        @DecimalMin("0.0") @Digits(integer = 6, fraction = 2)
        BigDecimal accuracyMeters,
        Instant estimatedArrivalAt
) {}
