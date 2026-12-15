package com.manzilflow.company.entity;

import com.manzilflow.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "companies")
public class Company extends BaseEntity {

    @Column(name = "company_name", nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(name = "gst_number")
    private String gstNumber;

    @Column(nullable = false)
    private String address;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "plan_name", nullable = false, length = 30)
    private String planName = "STANDARD";

    @Column(name = "max_drivers")
    private Integer maxDrivers;

    @Column(name = "max_shipments_per_month")
    private Integer maxShipmentsPerMonth;

    @Column(name = "monthly_price", precision = 12, scale = 2)
    private java.math.BigDecimal monthlyPrice;

    @Column(name = "plan_paid_until")
    private java.time.LocalDate planPaidUntil;

    @Column(name = "brand_color", length = 7)
    private String brandColor;

    @Column(name = "logo_storage_name")
    private String logoStorageName;

    @Column(name = "driver_trip_rate", precision = 12, scale = 2)
    private java.math.BigDecimal driverTripRate;
}
