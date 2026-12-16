package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Distance and fare maths for ManzilFlow Go. Pure functions so they are easy to test. */
public final class GoPricing {

    /** Straight-line distance is multiplied by this to approximate road distance. */
    public static final double ROAD_FACTOR = 1.3;

    private GoPricing() {}

    public static BigDecimal roadDistanceKm(double lat1, double lng1, double lat2, double lng2) {
        double radius = 6371.0088;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        double km = 2 * radius * Math.asin(Math.min(1, Math.sqrt(a))) * ROAD_FACTOR;
        return BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal fare(BigDecimal baseFare, BigDecimal perKm, BigDecimal minFare,
                                  BigDecimal distanceKm) {
        BigDecimal raw = baseFare.add(perKm.multiply(distanceKm));
        return raw.max(minFare).setScale(2, RoundingMode.HALF_UP);
    }
}
