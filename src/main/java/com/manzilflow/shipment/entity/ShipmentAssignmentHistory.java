package com.manzilflow.shipment.entity;

import com.manzilflow.common.entity.AuditableEntity;
import java.time.Instant;

import com.manzilflow.driver.entity.Driver;
import com.manzilflow.user.entity.User;
import com.manzilflow.vehicle.entity.Vehicle;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Column;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "shipment_assignment_history")
public class ShipmentAssignmentHistory extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false)
    private Shipment shipment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_driver_id")
    private Driver previousDriver;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_driver_id")
    private Driver newDriver;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_vehicle_id")
    private Vehicle previousVehicle;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_vehicle_id")
    private Vehicle newVehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_user_id", nullable = false)
    private User actor;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;
}
