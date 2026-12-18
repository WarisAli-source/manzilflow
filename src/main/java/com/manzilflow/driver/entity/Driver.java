package com.manzilflow.driver.entity;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.common.util.PhoneNumbers;
import com.manzilflow.company.entity.Company;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "drivers", uniqueConstraints = {
        @UniqueConstraint(name = "uk_drivers_company_code", columnNames = {"company_id", "driver_code"}),
        @UniqueConstraint(name = "uk_drivers_normalised_phone",
                columnNames = {"normalised_phone_number"})
})
public class Driver extends BaseEntity {

    @Column(name = "driver_code", nullable = false, length = 100)
    private String driverCode;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "phone_number", nullable = false, length = 50)
    private String phoneNumber;

    // Digits-with-country-code form of phoneNumber (PhoneNumbers.digits).
    // Driver OTP sign-in resolves a number globally, so this is unique
    // across all companies; maintained by the lifecycle callbacks below so
    // every write path (create, update, CSV import, Go approval) stays in sync.
    @Column(name = "normalised_phone_number", nullable = false, length = 30)
    private String normalisedPhoneNumber;

    @PrePersist
    @PreUpdate
    void normalisePhoneNumber() {
        normalisedPhoneNumber = PhoneNumbers.digits(phoneNumber);
    }

    @Column(name = "license_number", nullable = false, length = 100)
    private String licenseNumber;

    @Column(name = "license_expiry_date", nullable = false)
    private java.time.LocalDate licenseExpiryDate;

    @Column(nullable = false)
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(nullable = false)
    private boolean independent = false;

    @Column(name = "go_vehicle_type", length = 20)
    private String goVehicleType;

    @Column(name = "vehicle_number", length = 20)
    private String vehicleNumber;

    @Column(name = "go_online", nullable = false)
    private boolean goOnline = false;

    @Column(name = "go_lat", precision = 9, scale = 6)
    private java.math.BigDecimal goLat;

    @Column(name = "go_lng", precision = 9, scale = 6)
    private java.math.BigDecimal goLng;

    @Column(name = "go_location_at")
    private java.time.Instant goLocationAt;

    @Column(name = "go_release_count", nullable = false)
    private int goReleaseCount = 0;

    /** Test tool: while true the driver's location is fixed by a super admin and device GPS is ignored. */
    @Column(name = "go_location_pinned", nullable = false)
    private boolean goLocationPinned = false;
}
