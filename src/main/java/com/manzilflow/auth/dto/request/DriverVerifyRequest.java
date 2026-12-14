package com.manzilflow.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DriverVerifyRequest(
        @NotBlank @Size(max = 30) String phoneNumber,
        @NotBlank @Pattern(regexp = "\\d{6}") String code) {}
