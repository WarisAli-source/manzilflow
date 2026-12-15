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
@Table(name = "claims")
public class Claim extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false) private Shipment shipment;
    @Column(name = "claim_type", nullable = false, length = 20) private String claimType;
    @Column(nullable = false, length = 2000) private String description;
    @Column(name = "claimed_amount", nullable = false, precision = 12, scale = 2) private BigDecimal claimedAmount;
    @Column(nullable = false, length = 20) private String status;
    @Column(name = "approved_amount", precision = 12, scale = 2) private BigDecimal approvedAmount;
    @Column(name = "resolution_note", length = 1000) private String resolutionNote;
}
