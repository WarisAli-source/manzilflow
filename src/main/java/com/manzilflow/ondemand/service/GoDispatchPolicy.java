package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.ondemand.dto.GoDtos.*;
import com.manzilflow.ondemand.entity.GoFareRule;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoFareRuleRepository;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import com.manzilflow.platform.service.PlatformInsightsService;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Component;

/**
 * Who may take which Go order, and in what order drivers are offered it. Pure policy: it reads
 * driver and order state but never changes it, so the customer, admin and driver services can
 * all share one definition of "eligible".
 */
@Component
public class GoDispatchPolicy {

    public static final EnumSet<GoStatus> ACTIVE = EnumSet.of(GoStatus.ASSIGNED, GoStatus.PICKED_UP);
    public static final BigDecimal NEARBY_KM = BigDecimal.valueOf(15);

    private final GoOrderRepository orders;
    private final DriverRepository drivers;

    public GoDispatchPolicy(GoOrderRepository orders, DriverRepository drivers) {
        this.orders = orders;
        this.drivers = drivers;
    }

    public boolean hasActiveJob(Driver driver) {
        return orders.existsByDriverAndStatusIn(driver, ACTIVE);
    }

    public Set<Long> busyDriverIds() {
        return new HashSet<>(orders.findDriverIdsByStatusIn(ACTIVE));
    }

    public boolean licenceExpired(Driver driver) {
        return driver.getLicenseExpiryDate() == null
                || driver.getLicenseExpiryDate().isBefore(LocalDate.now(ZoneOffset.UTC));
    }

    /**
     * Whether this driver could take this order from the job board right
     * now, apart from being idle: online, active (driver and company),
     * vehicle-matched, licence in date, and within the board's pickup
     * radius when their location is known. Shared by the board listing
     * and the new-order alerts so a notified driver always sees the job.
     */
    public static final long DISPATCH_STEP_SECONDS = 25;
    public static final int DISPATCH_MAX_RANKS = 5;

    /**
     * Auto-dispatch: the nearest idle driver sees a new request immediately, the next nearest
     * {@value #DISPATCH_STEP_SECONDS} s later, and so on. After the fifth step everyone eligible sees it.
     */
    public boolean dispatchTurn(Driver me, GoOrder order, List<Driver> online, Set<Long> busy) {
        long age = Math.max(0, java.time.Duration.between(order.getCreatedAt(), Instant.now()).getSeconds());
        if (age >= DISPATCH_STEP_SECONDS * DISPATCH_MAX_RANKS) return true;
        List<Driver> ranked = online.stream()
                .filter(d -> !busy.contains(d.getId()) && boardEligible(d, order))
                .sorted(java.util.Comparator.comparing(d -> {
                    BigDecimal km = pickupDistanceKm(d, order);
                    return km == null ? BigDecimal.valueOf(9999) : km;
                }))
                .toList();
        int rank = 0;
        for (Driver d : ranked) {
            if (d.getId().equals(me.getId())) break;
            rank++;
        }
        return age >= (long) Math.min(rank, DISPATCH_MAX_RANKS) * DISPATCH_STEP_SECONDS;
    }

    public boolean boardEligible(Driver driver, GoOrder order) {
        if (!driver.isGoOnline() || !driver.isActive() || !driver.getCompany().isActive()
                || licenceExpired(driver) || !vehicleMatches(driver, order)) {
            return false;
        }
        BigDecimal away = pickupDistanceKm(driver, order);
        return away == null || away.compareTo(NEARBY_KM) <= 0;
    }

    public BigDecimal pickupDistanceKm(Driver driver, GoOrder order) {
        if (driver.getGoLat() == null || driver.getGoLng() == null) return null;
        return GoPricing.roadDistanceKm(driver.getGoLat().doubleValue(), driver.getGoLng().doubleValue(),
                order.getPickupLat().doubleValue(), order.getPickupLng().doubleValue());
    }

    /** Online, idle drivers who could accept this new open request. */
    public List<Driver> eligibleDriversFor(GoOrder order) {
        Set<Long> busy = busyDriverIds();
        return drivers.findAll().stream()
                .filter(d -> !busy.contains(d.getId()) && boardEligible(d, order))
                .toList();
    }

    public boolean vehicleMatches(Driver driver, GoOrder order) {
        String type = driver.getGoVehicleType();
        return type == null || type.isBlank() || type.equalsIgnoreCase(order.getVehicleType());
    }
}
