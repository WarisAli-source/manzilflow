package com.manzilflow.ondemand.entity;

import java.math.BigDecimal;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A payment from a driver to the platform that settles commission collected in cash. */
@Getter
@Setter
@Entity
@Table(name = "go_driver_settlements")
public class GoDriverSettlement extends BaseEntity {
    @Column(name = "driver_id", nullable = false) private Long driverId;
    @Column(nullable = false) private BigDecimal amount;
    @Column(length = 100) private String reference;
    @Column(length = 300) private String note;
}
