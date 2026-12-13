package com.manzilflow.customer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CustomerPhoneCodeRequest(
        @NotBlank @Size(max = 20) String phoneNumber,
        @NotBlank @Pattern(regexp = "\\d{6}") String code
) {}
