package com.manzilflow.user.dto.response;


import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
public record UserResponse(
        Long id,
        String firstName,
        String lastName,
        String email,
        Role role,
        Long driverId,
        boolean enabled
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getRole(),
                user.getDriver() == null ? null : user.getDriver().getId(),
                user.isEnabled()
        );
    }
}
