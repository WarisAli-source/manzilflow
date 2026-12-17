package com.manzilflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.ondemand.service.GoPricing;
import com.manzilflow.security.service.JwtService;
import org.junit.jupiter.api.Test;

/** Pure-logic unit tests for fare maths and token handling. */
class CoreLogicUnitTests {

    private static final String SECRET = "unit-test-secret-key-at-least-32-chars-long";

    // ---- GoPricing ----

    @Test
    void fareRoundsHalfUpToTwoDecimals() {
        BigDecimal fare = GoPricing.fare(new BigDecimal("10.005"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
        assertEquals(new BigDecimal("10.01"), fare);
    }

    @Test
    void fareNeverDropsBelowMinimum() {
        BigDecimal fare = GoPricing.fare(new BigDecimal("5"), new BigDecimal("1"),
                new BigDecimal("49"), new BigDecimal("2"));
        assertEquals(new BigDecimal("49.00"), fare);
    }

    @Test
    void fareWithZeroDistanceAndZeroMinimumIsBaseFare() {
        BigDecimal fare = GoPricing.fare(new BigDecimal("30"), new BigDecimal("9"),
                BigDecimal.ZERO, BigDecimal.ZERO);
        assertEquals(new BigDecimal("30.00"), fare);
    }

    @Test
    void roadDistanceIsSymmetric() {
        BigDecimal there = GoPricing.roadDistanceKm(18.5204, 73.8567, 19.0760, 72.8777);
        BigDecimal back = GoPricing.roadDistanceKm(19.0760, 72.8777, 18.5204, 73.8567);
        assertEquals(there, back);
        assertTrue(there.doubleValue() > 100 && there.doubleValue() < 220, there.toString());
    }

    @Test
    void roadDistanceHandlesAntipodalPoints() {
        BigDecimal km = GoPricing.roadDistanceKm(0, 0, 0, 180);
        assertTrue(km.doubleValue() > 20000, km.toString());
    }

    // ---- JwtService ----

    @Test
    void generatedTokenRoundTripsSubjectAndExpiry() {
        JwtService jwt = new JwtService(SECRET, 60_000);
        String token = jwt.generateToken("admin@example.test");
        assertEquals("admin@example.test", jwt.extractEmail(token));
        assertTrue(jwt.isValid(token, "admin@example.test"));
        assertFalse(jwt.isValid(token, "other@example.test"));
        Instant expiry = jwt.extractExpiration(token);
        assertTrue(expiry.isAfter(Instant.now()));
        assertTrue(expiry.isBefore(Instant.now().plusSeconds(120)));
    }

    @Test
    void generatedTokenCarriesCustomClaim() {
        JwtService jwt = new JwtService(SECRET, 60_000);
        String token = jwt.generateToken("+919800000000", "role", "SUPER_ADMIN");
        assertEquals("+919800000000", jwt.extractEmail(token));
        assertEquals("SUPER_ADMIN", jwt.extractClaim(token, "role"));
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwt = new JwtService(SECRET, 60_000);
        String token = jwt.generateToken("admin@example.test");
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThrows(Exception.class, () -> jwt.extractEmail(tampered));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService issuer = new JwtService(SECRET, 60_000);
        JwtService verifier = new JwtService("another-secret-key-at-least-32-chars!!", 60_000);
        String token = issuer.generateToken("admin@example.test");
        assertThrows(Exception.class, () -> verifier.extractEmail(token));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        JwtService jwt = new JwtService(SECRET, 1);
        String token = jwt.generateToken("admin@example.test");
        Thread.sleep(50);
        assertThrows(Exception.class, () -> jwt.extractEmail(token));
    }

    @Test
    void nonPositiveExpirationIsRejectedAtConstruction() {
        assertThrows(IllegalArgumentException.class, () -> new JwtService(SECRET, 0));
        assertThrows(IllegalArgumentException.class, () -> new JwtService(SECRET, -5));
    }

    @Test
    void hashTokenIsDeterministicSha256Hex() {
        JwtService jwt = new JwtService(SECRET, 60_000);
        String hash = jwt.hashToken("some-token");
        assertEquals(hash, jwt.hashToken("some-token"));
        assertNotEquals(hash, jwt.hashToken("other-token"));
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }
}
