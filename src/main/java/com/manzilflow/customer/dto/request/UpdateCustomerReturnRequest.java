package com.manzilflow.customer.dto.request;

import com.manzilflow.customer.entity.CustomerReturnStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateCustomerReturnRequest(
        @NotNull CustomerReturnStatus status,
        @Size(max = 2000) String companyNote
) {}
