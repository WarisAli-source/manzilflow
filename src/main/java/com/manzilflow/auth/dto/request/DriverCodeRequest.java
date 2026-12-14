package com.manzilflow.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DriverCodeRequest(@NotBlank @Size(max = 30) String phoneNumber) {}
