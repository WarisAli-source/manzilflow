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
@Table(name = "announcements")
public class Announcement extends BaseEntity {
    @Column(nullable = false, length = 500) private String message;
    @Column(nullable = false, length = 10) private String severity;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "expires_at") private Instant expiresAt;
}
