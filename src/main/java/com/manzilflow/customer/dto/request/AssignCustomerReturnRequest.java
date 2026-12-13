package com.manzilflow.customer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssignCustomerReturnRequest(
        @NotNull Long driverId,
        @NotNull Long vehicleId,
        @NotBlank @Size(max = 1000) String returnDestinationAddress
) {}
