package com.manzilflow.ops.entity;

import java.math.BigDecimal;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "rate_cards")
public class RateCard extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false) private Company company;
    @Column(nullable = false, length = 100) private String name;
    @Column(name = "max_weight_kg") private BigDecimal maxWeightKg;
    @Column(name = "base_charge", nullable = false) private BigDecimal baseCharge;
    @Column(name = "per_kg", nullable = false) private BigDecimal perKg;
    @Column(name = "per_km", nullable = false) private BigDecimal perKm;
    @Column(nullable = false) private boolean active = true;
}
