package com.manzilflow.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterCompanyRequest(
        @NotBlank String companyName,
        @NotBlank @Email String companyEmail,
        @NotBlank String companyPhone,
        String gstNumber,
        @NotBlank String address,
        @NotBlank String firstName,
        @NotBlank String lastName,
        @NotBlank @Email String email,
        @NotBlank @Size(min = 8) String password
) {}
