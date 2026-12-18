package com.manzilflow.ondemand.entity;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_order_proofs")
public class GoOrderProof extends BaseEntity {
    @Column(name = "order_id", nullable = false, unique = true) private Long orderId;
    @Column(name = "content_type", nullable = false, length = 100) private String contentType;
    @Column(nullable = false) private byte[] data;
}
