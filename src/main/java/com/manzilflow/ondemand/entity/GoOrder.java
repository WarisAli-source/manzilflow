package com.manzilflow.ondemand.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.manzilflow.common.entity.BaseEntity;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.driver.entity.Driver;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_orders")
public class GoOrder extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false) private Customer customer;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id") private Driver driver;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private GoStatus status = GoStatus.REQUESTED;
    @Column(name = "vehicle_type", nullable = false, length = 20) private String vehicleType;
    @Column(name = "pickup_address", nullable = false, length = 300) private String pickupAddress;
    @Column(name = "pickup_lat", nullable = false) private BigDecimal pickupLat;
    @Column(name = "pickup_lng", nullable = false) private BigDecimal pickupLng;
    @Column(name = "drop_address", nullable = false, length = 300) private String dropAddress;
    @Column(name = "drop_lat", nullable = false) private BigDecimal dropLat;
    @Column(name = "drop_lng", nullable = false) private BigDecimal dropLng;
    @ElementCollection
    @CollectionTable(name = "go_order_stops", joinColumns = @JoinColumn(name = "order_id"))
    @OrderColumn(name = "stop_order")
    private List<GoStop> stops = new ArrayList<>();
    @Column(name = "item_description", length = 300) private String itemDescription;
    @Column(name = "receiver_name", nullable = false, length = 100) private String receiverName;
    @Column(name = "receiver_phone", nullable = false, length = 20) private String receiverPhone;
    @Column(name = "distance_km", nullable = false) private BigDecimal distanceKm;
    @Column(nullable = false) private BigDecimal fare;
    @Column(name = "payment_mode", nullable = false, length = 10) private String paymentMode = "CASH";
    @Column(name = "delivery_code", nullable = false, length = 6) private String deliveryCode;
    @Column(name = "code_attempts", nullable = false) private int codeAttempts;
    @Column(name = "driver_lat") private BigDecimal driverLat;
    @Column(name = "driver_lng") private BigDecimal driverLng;
    @Column(name = "driver_location_at") private Instant driverLocationAt;
    @Column(name = "assigned_at") private Instant assignedAt;
    @Column(name = "picked_up_at") private Instant pickedUpAt;
    @Column(name = "delivered_at") private Instant deliveredAt;
    @Column(name = "cancelled_at") private Instant cancelledAt;
    @Column(name = "cancel_reason", length = 200) private String cancelReason;
    private Integer rating;
    @Column(name = "customer_rating") private Integer customerRating;
    @Column(name = "cancel_fee", nullable = false) private java.math.BigDecimal cancelFee = java.math.BigDecimal.ZERO;
    @Column(name = "scheduled_for") private Instant scheduledFor;
    @Column(nullable = false) private java.math.BigDecimal discount = java.math.BigDecimal.ZERO;
    @Column(nullable = false) private java.math.BigDecimal tip = java.math.BigDecimal.ZERO;
    @Column(name = "commission") private BigDecimal commission;
}
