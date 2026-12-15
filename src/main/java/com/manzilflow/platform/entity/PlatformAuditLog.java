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
@Table(name = "platform_audit_logs")
public class PlatformAuditLog extends BaseEntity {
    @Column(nullable = false, length = 100) private String actor;
    @Column(nullable = false, length = 60) private String action;
    @Column(name = "company_id") private Long companyId;
    @Column(length = 500) private String detail;
}
