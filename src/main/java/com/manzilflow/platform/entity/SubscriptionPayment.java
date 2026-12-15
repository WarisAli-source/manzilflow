package com.manzilflow.platform.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "subscription_payments")
public class SubscriptionPayment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false) private Company company;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal amount;
    @Column(nullable = false) private int months;
    @Column(name = "paid_on", nullable = false) private LocalDate paidOn;
    @Column(nullable = false, length = 30) private String method;
    @Column(length = 100) private String reference;
}
