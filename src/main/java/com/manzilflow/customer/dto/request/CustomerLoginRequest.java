package com.manzilflow.customer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CustomerLoginRequest(
        @NotBlank @Size(max = 20) String phoneNumber,
        @NotBlank String password
) {}
