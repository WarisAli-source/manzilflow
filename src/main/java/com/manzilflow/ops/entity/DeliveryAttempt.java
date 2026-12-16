package com.manzilflow.ops.entity;

import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.entity.Shipment;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** One failed delivery try (NDR: non-delivery report). */
@Getter
@Setter
@Entity
@Table(name = "delivery_attempts")
public class DeliveryAttempt extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false) private Shipment shipment;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id") private Driver driver;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private NdrReason reason;
    @Column(length = 500) private String note;
    @Column(name = "attempted_at", nullable = false) private Instant attemptedAt;
    @Column(name = "reattempt_on") private LocalDate reattemptOn;
    @Column(nullable = false) private boolean resolved;
    @Column(name = "resolution_note", length = 500) private String resolutionNote;
}
