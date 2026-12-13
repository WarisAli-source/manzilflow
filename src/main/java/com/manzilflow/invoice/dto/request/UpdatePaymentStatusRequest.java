package com.manzilflow.invoice.dto.request;


import com.manzilflow.invoice.entity.PaymentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePaymentStatusRequest(@NotNull PaymentStatus status) {}
