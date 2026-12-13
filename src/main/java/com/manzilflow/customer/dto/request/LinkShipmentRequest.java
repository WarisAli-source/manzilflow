package com.manzilflow.customer.dto.request;

import jakarta.validation.constraints.NotBlank;

public record LinkShipmentRequest(@NotBlank String invitationToken) {}
