package com.manzilflow.ondemand.entity;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_promo_codes")
public class GoPromoCode extends BaseEntity {
    @Column(nullable = false, unique = true, length = 30) private String code;
    @Column(name = "percent_off", nullable = false) private int percentOff;
    @Column(name = "max_discount", nullable = false) private BigDecimal maxDiscount;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "expires_at") private Instant expiresAt;
    @Column(name = "uses_left") private Integer usesLeft;
}
