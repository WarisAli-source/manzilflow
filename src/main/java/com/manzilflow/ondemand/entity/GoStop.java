package com.manzilflow.ondemand.entity;

import java.math.BigDecimal;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class GoStop {
    @Column(name = "stop_address", nullable = false, length = 300)
    private String address;
    @Column(name = "stop_lat", nullable = false)
    private BigDecimal latitude;
    @Column(name = "stop_lng", nullable = false)
    private BigDecimal longitude;
    protected GoStop() {}
    public GoStop(String address, BigDecimal latitude, BigDecimal longitude) {
        this.address = address; this.latitude = latitude; this.longitude = longitude;
    }
    public String getAddress() { return address; }
    public BigDecimal getLatitude() { return latitude; }
    public BigDecimal getLongitude() { return longitude; }
}