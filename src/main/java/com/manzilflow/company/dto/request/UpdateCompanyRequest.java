package com.manzilflow.company.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record UpdateCompanyRequest(
        @NotBlank String companyName,
        @NotBlank @Email String email,
        @NotBlank String phone,
        String gstNumber,
        @NotBlank String address
) {}
