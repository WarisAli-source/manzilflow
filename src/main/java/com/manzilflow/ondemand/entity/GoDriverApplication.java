package com.manzilflow.ondemand.entity;

import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_driver_applications")
public class GoDriverApplication extends BaseEntity {

    public enum Status { DRAFT, SUBMITTED, NEEDS_CHANGES, APPROVED, REJECTED, SUSPENDED }

    @Column(nullable = false, unique = true, length = 320) private String email;
    @Column(name = "phone_number", nullable = false, unique = true, length = 20) private String phoneNumber;
    @Column(name = "password_hash", nullable = false, length = 100) private String passwordHash;
    @Column(name = "token_hash", nullable = false, length = 64) private String tokenHash;
    @Column(name = "full_name", nullable = false, length = 100) private String fullName;
    @Column(length = 80) private String city;
    @Column(name = "date_of_birth") private LocalDate dateOfBirth;
    @Column(name = "vehicle_type", length = 20) private String vehicleType;
    @Column(name = "vehicle_number", length = 20) private String vehicleNumber;
    @Column(name = "vehicle_model", length = 80) private String vehicleModel;
    @Column(name = "license_number", length = 50) private String licenseNumber;
    @Column(name = "license_expiry") private LocalDate licenseExpiry;
    @Column(name = "id_proof_type", length = 20) private String idProofType;
    @Column(name = "id_proof_number", length = 40) private String idProofNumber;
    @Column(name = "payout_upi", length = 80) private String payoutUpi;
    @Column(name = "payout_account_name", length = 100) private String payoutAccountName;
    @Column(name = "payout_account_number", length = 30) private String payoutAccountNumber;
    @Column(name = "payout_ifsc", length = 15) private String payoutIfsc;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Column(name = "review_note", length = 300) private String reviewNote;
    @Column(name = "reviewed_by") private String reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "submitted_at") private Instant submittedAt;
    @Column(name = "driver_id") private Long driverId;
}
