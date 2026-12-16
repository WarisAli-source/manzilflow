package com.manzilflow.ops.entity;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.entity.Shipment;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** Cash on delivery: to collect, collected by the driver, handed to the office, paid to the sender. */
@Getter
@Setter
@Entity
@Table(name = "cod_entries")
public class CodEntry extends BaseEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false, unique = true) private Shipment shipment;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false) private Company company;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id") private Driver driver;
    @Column(nullable = false) private BigDecimal amount;
    @Column(name = "collected_at") private Instant collectedAt;
    @Column(name = "handed_over_at") private Instant handedOverAt;
    @Column(name = "remitted_at") private Instant remittedAt;
    @Column(name = "remittance_ref", length = 100) private String remittanceRef;
}
