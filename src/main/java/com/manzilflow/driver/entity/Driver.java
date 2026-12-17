package com.manzilflow.driver.entity;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "drivers", uniqueConstraints = {
        @UniqueConstraint(name = "uk_drivers_company_code", columnNames = {"company_id", "driver_code"})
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
}
