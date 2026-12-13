package com.manzilflow.user.dto.request;


import com.manzilflow.user.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @NotBlank String firstName,
        @NotBlank String lastName,
        @NotBlank @Email String email,
        @Size(min = 8) String password,
        @NotNull Role role,
        @NotNull Boolean enabled,
        Long driverId
) {}
