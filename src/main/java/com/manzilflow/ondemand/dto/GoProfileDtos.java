package com.manzilflow.ondemand.dto;

import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class GoProfileDtos {

    private GoProfileDtos() {}

    public record ProfileRequest(
            @NotBlank @Size(max = 100) String fullName,
            @Email @Size(max = 320) String email,
            @Size(max = 500) String photoUrl,
            @Size(max = 100) String emergencyName,
            @Size(max = 20) String emergencyPhone) {}

    public record PlaceRequest(
            @NotBlank @Size(max = 30) String label,
            @NotBlank @Size(max = 300) String address,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {}

    public record PlaceResponse(Long id, String label, String address, double lat, double lng) {}

    public record ProfileResponse(
            String phoneNumber, String email, String fullName, String photoUrl,
            String emergencyName, String emergencyPhone, boolean complete, List<PlaceResponse> places) {}
}
