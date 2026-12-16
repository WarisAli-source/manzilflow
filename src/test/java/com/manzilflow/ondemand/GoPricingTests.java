package com.manzilflow.ondemand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import com.manzilflow.ondemand.service.GoPricing;
import org.junit.jupiter.api.Test;

class GoPricingTests {

    @Test
    void samePointIsZeroDistanceAndChargesMinimumFare() {
        BigDecimal km = GoPricing.roadDistanceKm(28.6139, 77.2090, 28.6139, 77.2090);
        assertEquals(0, km.compareTo(BigDecimal.ZERO));
        BigDecimal fare = GoPricing.fare(new BigDecimal("20"), new BigDecimal("8"),
                new BigDecimal("40"), km);
        assertEquals(new BigDecimal("40.00"), fare);
    }

    @Test
    void longerTripCostsBaseFarePlusPerKilometre() {
        BigDecimal fare = GoPricing.fare(new BigDecimal("20"), new BigDecimal("8"),
                new BigDecimal("40"), new BigDecimal("10.00"));
        assertEquals(new BigDecimal("100.00"), fare);
    }

    @Test
    void roadDistanceIsLongerThanStraightLine() {
        // Connaught Place to India Gate is roughly 2.5 km straight, so 3 to 4 km by road estimate
        BigDecimal km = GoPricing.roadDistanceKm(28.6315, 77.2167, 28.6129, 77.2295);
        assertTrue(km.doubleValue() > 2.5 && km.doubleValue() < 5.0, km.toString());
    }
}
