package com.manzilflow.company.entity;

import com.manzilflow.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "companies")
public class Company extends BaseEntity {

    @Column(name = "company_name", nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(name = "gst_number")
    private String gstNumber;

    @Column(nullable = false)
    private String address;

    @Column(nullable = false)
    private boolean active = true;
}
