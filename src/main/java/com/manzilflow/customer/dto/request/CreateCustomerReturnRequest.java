package com.manzilflow.customer.dto.request;

import com.manzilflow.customer.entity.CustomerReturnReason;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateCustomerReturnRequest(
        @NotNull CustomerReturnReason reason,
        @NotBlank @Size(max = 2000) String description
) {}
