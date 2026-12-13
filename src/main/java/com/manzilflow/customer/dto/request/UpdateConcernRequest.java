package com.manzilflow.customer.dto.request;

import com.manzilflow.customer.entity.ConcernStatus;
import jakarta.validation.constraints.Size;

public record UpdateConcernRequest(
        ConcernStatus status,
        @Size(max = 4000) String companyResponse,
        Long assignedUserId
) {}
