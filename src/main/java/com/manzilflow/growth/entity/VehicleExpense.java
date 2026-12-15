package com.manzilflow.growth.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.vehicle.entity.Vehicle;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "vehicle_expenses")
public class VehicleExpense extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false) private Vehicle vehicle;
    @Column(name = "expense_type", nullable = false, length = 20) private String expenseType;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal amount;
    @Column(name = "expense_date", nullable = false) private LocalDate expenseDate;
    @Column(length = 500) private String notes;
}
