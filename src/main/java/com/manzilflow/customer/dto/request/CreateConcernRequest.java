package com.manzilflow.customer.dto.request;

import com.manzilflow.customer.entity.ConcernCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateConcernRequest(
        @NotNull ConcernCategory category,
        @NotBlank @Size(max = 4000) String description
) {}
