package com.manzilflow.auth.dto.response;

import com.manzilflow.user.entity.Role;

public record AuthResponse(
        String accessToken,
        Long companyId,
        String email,
        String firstName,
        String lastName,
        Role role,
        boolean mustChangePassword
) {}
