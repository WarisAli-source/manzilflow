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
@Table(name = "go_customer_profiles")
public class GoCustomerProfile extends BaseEntity {

    @Column(name = "customer_id", nullable = false, unique = true)
    private Long customerId;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "photo_url", length = 500)
    private String photoUrl;

    @Column(name = "emergency_name", length = 100)
    private String emergencyName;

    @Column(name = "emergency_phone", length = 20)
    private String emergencyPhone;
}
