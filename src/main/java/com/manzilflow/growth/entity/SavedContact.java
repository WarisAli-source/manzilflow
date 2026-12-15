package com.manzilflow.growth.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.vehicle.entity.Vehicle;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "saved_contacts")
public class SavedContact extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;
    @Column(nullable = false) private String name;
    @Column(nullable = false, length = 50) private String phone;
    @Column(length = 320) private String email;
    @Column(name = "pickup_address", length = 1000) private String pickupAddress;
    @Column(name = "delivery_address", length = 1000) private String deliveryAddress;
    @Column(name = "credit_limit", precision = 12, scale = 2) private BigDecimal creditLimit;
}
