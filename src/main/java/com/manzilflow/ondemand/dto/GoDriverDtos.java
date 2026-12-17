package com.manzilflow.ondemand.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class GoDriverDtos {

    private GoDriverDtos() {}

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(min = 10, max = 15) String phoneNumber,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record DetailsRequest(
            @Size(max = 100) String fullName, @Size(max = 80) String city, LocalDate dateOfBirth,
            @Size(max = 20) String vehicleType, @Size(max = 20) String vehicleNumber, @Size(max = 80) String vehicleModel,
            @Size(max = 50) String licenseNumber, LocalDate licenseExpiry,
            @Size(max = 20) String idProofType, @Size(max = 40) String idProofNumber,
            @Size(max = 80) String payoutUpi, @Size(max = 100) String payoutAccountName,
            @Size(max = 30) String payoutAccountNumber, @Size(max = 15) String payoutIfsc) {}

    public record NoteRequest(@NotBlank @Size(max = 300) String note) {}

    public record DocumentInfo(String type, String originalName, String contentType, Instant uploadedAt) {}

    public record ApplicationDetail(
            Long id, String status, String reviewNote, String email, String phoneNumber, String fullName, String city,
            LocalDate dateOfBirth, String vehicleType, String vehicleNumber, String vehicleModel,
            String licenseNumber, LocalDate licenseExpiry, String idProofType, String idProofNumber,
            String payoutUpi, String payoutAccountName, String payoutAccountNumber, String payoutIfsc,
            Instant submittedAt, Instant reviewedAt, String reviewedBy, Long driverId,
            List<String> missing, List<DocumentInfo> documents) {}

    public record ApplicationSummary(
            Long id, String status, String fullName, String email, String phoneNumber, String city,
            String vehicleType, String vehicleNumber, Instant createdAt, Instant submittedAt) {}

    public record Session(String token, ApplicationDetail application) {}
}
