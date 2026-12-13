package com.manzilflow.customer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CustomerPhoneRequest(@NotBlank @Size(max = 20) String phoneNumber) {}
