package com.manzilflow.ondemand.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_fare_rules")
public class GoFareRule {
    @Id @Column(name = "vehicle_type", length = 20) private String vehicleType;
    @Column(name = "base_fare", nullable = false) private BigDecimal baseFare;
    @Column(name = "per_km", nullable = false) private BigDecimal perKm;
    @Column(name = "min_fare", nullable = false) private BigDecimal minFare;
    @Column(name = "commission_pct", nullable = false) private BigDecimal commissionPct = new BigDecimal("10");
}
