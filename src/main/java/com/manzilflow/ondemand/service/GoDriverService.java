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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

/** Everything a signed-in Go driver does: go online, take jobs, work them, get paid. */
@Service
public class GoDriverService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_CODE_ATTEMPTS = 5;

    private final GoOrderRepository orders;
    private final GoFareRuleRepository fares;
    private final DriverRepository drivers;
    private final UserRepository users;
    private final GoNotifier notifier;
    private final GoDispatchPolicy policy;
    private final com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements;

    public GoDriverService(GoOrderRepository orders, GoFareRuleRepository fares, DriverRepository drivers,
                           UserRepository users, GoNotifier notifier, GoDispatchPolicy policy,
                           com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements) {
        this.orders = orders;
        this.fares = fares;
        this.drivers = drivers;
        this.users = users;
        this.notifier = notifier;
        this.policy = policy;
        this.settlements = settlements;
    }


    @Transactional(readOnly = true)
    public List<OrderResponse> driverJobs(Authentication authentication) {
        Driver driver = currentDriver(authentication);
        return orders.findAllByDriverAndStatusInOrderByIdDesc(driver, GoDispatchPolicy.ACTIVE).stream()
                .map(o -> OrderResponse.from(o, false)).toList();
    }

    @Transactional
    public OrderResponse pickup(Authentication authentication, Long id) {
        GoOrder order = driverOrder(authentication, id);
        if (order.getStatus() != GoStatus.ASSIGNED) {
            throw new IllegalArgumentException("Order is not waiting for pickup");
        }
        order.setStatus(GoStatus.PICKED_UP);
        order.setPickedUpAt(Instant.now());
        notifier.pickedUp(order);
        return OrderResponse.from(order, false);
    }

    @Transactional
    public void location(Authentication authentication, Long id, LocationRequest request) {
        GoOrder order = driverOrder(authentication, id);
        if (order.getStatus() != GoStatus.ASSIGNED && order.getStatus() != GoStatus.PICKED_UP) {
            throw new IllegalArgumentException("Order is not active");
        }
        Driver me = currentDriver(authentication);
        if (me.isGoLocationPinned()) return; // location is fixed by a super admin for testing
        order.setDriverLat(request.latitude());
        order.setDriverLng(request.longitude());
        order.setDriverLocationAt(Instant.now());
        me.setGoLat(request.latitude());
        me.setGoLng(request.longitude());
        me.setGoLocationAt(Instant.now());
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public OrderResponse deliver(Authentication authentication, Long id, String code) {
        GoOrder order = driverOrder(authentication, id);
        if (order.getStatus() != GoStatus.PICKED_UP) {
            throw new IllegalArgumentException("Pick the order up before delivering it");
        }
        if (order.getCodeAttempts() >= MAX_CODE_ATTEMPTS) {
            throw new IllegalArgumentException("Too many wrong codes; contact support");
        }
        if (!order.getDeliveryCode().equals(code.trim())) {
            order.setCodeAttempts(order.getCodeAttempts() + 1);
            orders.saveAndFlush(order);
            throw new IllegalArgumentException("Incorrect delivery code");
        }
        order.setStatus(GoStatus.DELIVERED);
        order.setDeliveredAt(Instant.now());
        fares.findById(order.getVehicleType()).ifPresent(rule -> order.setCommission(
                order.getFare().multiply(rule.getCommissionPct()).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP)));
        notifier.delivered(order);
        return OrderResponse.from(order, false);
    }

    @Transactional
    public OrderResponse rateCustomer(Authentication authentication, Long id, int rating) {
        GoOrder order = driverOrder(authentication, id);
        if (order.getStatus() != GoStatus.DELIVERED) {
            throw new IllegalArgumentException("Only delivered orders can be rated");
        }
        if (order.getCustomerRating() != null) {
            throw new DataConflictException("You have already rated this customer");
        }
        order.setCustomerRating(rating);
        return OrderResponse.from(order, false);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> trips(Authentication authentication, Pageable pageable) {
        Driver driver = currentDriver(authentication);
        return orders.findByDriverAndStatusOrderByIdDesc(driver, GoStatus.DELIVERED, pageable)
                .map(order -> OrderResponse.from(order, false));
    }

    @Transactional(readOnly = true)
    public DriverEarnings earnings(Authentication authentication) {
        Driver driver = currentDriver(authentication);
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Kolkata");
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.LocalDate weekStart = today.with(java.time.DayOfWeek.MONDAY);
        BigDecimal day = BigDecimal.ZERO, week = BigDecimal.ZERO, month = BigDecimal.ZERO, total = BigDecimal.ZERO, commission = BigDecimal.ZERO;
        int trips = 0, ratings = 0, sum = 0;
        List<GoOrder> delivered = new java.util.ArrayList<>();
        for (GoOrder o : orders.findAllByDriverOrderByIdDesc(driver)) {
            if (o.getStatus() != GoStatus.DELIVERED) continue;
            trips++;
            delivered.add(o);
            BigDecimal fare = o.getFare();
            total = total.add(fare);
            if (o.getCommission() != null) commission = commission.add(o.getCommission());
            java.time.LocalDate when = (o.getDeliveredAt() == null ? o.getCreatedAt() : o.getDeliveredAt()).atZone(zone).toLocalDate();
            if (when.equals(today)) day = day.add(fare);
            if (!when.isBefore(weekStart)) week = week.add(fare);
            if (when.getYear() == today.getYear() && when.getMonth() == today.getMonth()) month = month.add(fare);
            if (o.getRating() != null) { ratings++; sum += o.getRating(); }
        }
        List<SettlementRow> settlementRows = settlements.findByDriverIdOrderByIdDesc(driver.getId()).stream()
                .map(x -> new SettlementRow(x.getId(), x.getAmount(), x.getReference(), x.getNote(), x.getCreatedAt())).toList();
        BigDecimal settled = settlementRows.stream().map(SettlementRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DriverEarnings(day, week, month, total, trips, ratings == 0 ? null : (double) sum / ratings, ratings,
                delivered.stream().limit(20).map(o -> OrderResponse.from(o, false)).toList(),
                commission, total.subtract(commission), settled, commission.subtract(settled), settlementRows);
    }

    // ---- driver job board ----


    @Transactional
    public DriverProfile setOnline(Authentication authentication, OnlineRequest request) {
        Driver driver = currentDriver(authentication);
        if (request.online() && !driver.isActive()) {
            throw new IllegalArgumentException("Your account is not active");
        }
        driver.setGoOnline(request.online());
        if (!driver.isGoLocationPinned() && request.latitude() != null && request.longitude() != null) {
            driver.setGoLat(request.latitude());
            driver.setGoLng(request.longitude());
            driver.setGoLocationAt(Instant.now());
        }
        return profileOf(driver);
    }

    @Transactional(readOnly = true)
    public DriverProfile driverProfile(Authentication authentication) {
        return profileOf(currentDriver(authentication));
    }

    @Transactional(readOnly = true)
    public List<AvailableJob> availableJobs(Authentication authentication) {
        Driver driver = currentDriver(authentication);
        if (!driver.isGoOnline() || !driver.isActive() || policy.hasActiveJob(driver)) return List.of();
        List<AvailableJob> result = new java.util.ArrayList<>();
        java.util.Map<String, BigDecimal> pcts = new java.util.HashMap<>();
        fares.findAll().forEach(f -> pcts.put(f.getVehicleType(), f.getCommissionPct()));
        List<Driver> online = drivers.findAllByGoOnlineTrue();
        Set<Long> busy = policy.busyDriverIds();
        for (GoOrder o : orders.findTop50ByStatusOrderByIdAsc(GoStatus.REQUESTED)) {
            if (o.getScheduledFor() != null && o.getScheduledFor().isAfter(Instant.now().plusSeconds(30 * 60))) continue;
            if (!policy.boardEligible(driver, o)) continue;
            if (!policy.dispatchTurn(driver, o, online, busy)) continue;
            BigDecimal away = policy.pickupDistanceKm(driver, o);
            result.add(new AvailableJob(o.getId(), o.getVehicleType(), o.getPickupAddress(), o.getPickupLat(),
                    o.getPickupLng(), o.getDropAddress(), o.getDropLat(), o.getDropLng(), o.getItemDescription(),
                    o.getDistanceKm(), o.getFare(), earnFor(o, pcts), away, o.getPaymentMode(), o.getCreatedAt()));
        }
        result.sort(java.util.Comparator.comparing(
                (AvailableJob j) -> j.pickupDistanceKm() == null ? BigDecimal.valueOf(9999) : j.pickupDistanceKm()));
        return result;
    }

    @Transactional
    public OrderResponse accept(Authentication authentication, Long id) {
        Driver driver = currentDriver(authentication);
        GoOrder order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() != GoStatus.REQUESTED) {
            throw new DataConflictException("This order was just taken by another driver");
        }
        if (!driver.isGoOnline()) {
            throw new DataConflictException("Go online before accepting a delivery");
        }
        if (!driver.isActive()) throw new IllegalArgumentException("Your account is not active");
        if (order.getScheduledFor() != null && order.getScheduledFor().isAfter(Instant.now().plusSeconds(30 * 60))) {
            throw new IllegalArgumentException("This scheduled order opens 30 minutes before pickup");
        }
        if (!policy.vehicleMatches(driver, order)) {
            throw new IllegalArgumentException("This order needs a different vehicle");
        }
        if (policy.licenceExpired(driver)) {
            throw new IllegalArgumentException("Your driving licence has expired");
        }
        if (policy.hasActiveJob(driver)) {
            throw new DataConflictException("Finish your current delivery first");
        }
        order.setDriver(driver);
        order.setStatus(GoStatus.ASSIGNED);
        order.setAssignedAt(Instant.now());
        order.setPickedUpAt(null);
        order.setCodeAttempts(0);
        order.setDriverLat(driver.getGoLat());
        order.setDriverLng(driver.getGoLng());
        order.setDriverLocationAt(driver.getGoLat() == null ? null : driver.getGoLocationAt());
        notifier.assigned(order, driver);
        return OrderResponse.from(order, false);
    }

    @Transactional
    public DriverProfile updateVehicle(Authentication authentication, VehicleRequest request) {
        Driver driver = currentDriver(authentication);
        String type = request.vehicleType().trim().toUpperCase(Locale.ROOT);
        if (fares.findById(type).isEmpty()) throw new IllegalArgumentException("Unknown vehicle type");
        if (policy.hasActiveJob(driver)) throw new DataConflictException("Finish your current delivery first");
        driver.setGoVehicleType(type);
        String number = request.vehicleNumber() == null ? "" : request.vehicleNumber().trim().toUpperCase(Locale.ROOT);
        driver.setVehicleNumber(number.isEmpty() ? null : number);
        return profileOf(driver);
    }

    /** A driver gives back a job they have not picked up yet; it returns to the open board. */
    @Transactional
    public void release(Authentication authentication, Long id) {
        GoOrder order = driverOrder(authentication, id);
        if (order.getStatus() != GoStatus.ASSIGNED) {
            throw new IllegalArgumentException("Only jobs that are not picked up can be released");
        }
        Driver me = currentDriver(authentication);
        me.setGoReleaseCount(me.getGoReleaseCount() + 1);
        notifier.released();
        if (me.getGoReleaseCount() % 5 == 0) me.setGoOnline(false); // repeated releases: forced offline
        order.setDriver(null);
        order.setStatus(GoStatus.REQUESTED);
        order.setAssignedAt(null);
        order.setCodeAttempts(0);
        order.setDriverLat(null);
        order.setDriverLng(null);
        order.setDriverLocationAt(null);
    }


    private BigDecimal earnFor(GoOrder o, java.util.Map<String, BigDecimal> pcts) {
        BigDecimal pct = pcts.getOrDefault(o.getVehicleType(), BigDecimal.ZERO);
        BigDecimal cut = o.getFare().multiply(pct).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        return o.getFare().subtract(cut);
    }

    private DriverProfile profileOf(Driver d) {
        Object[] stats = orders.ratingStats(d).get(0);
        Double avg = stats[0] == null ? null : ((Number) stats[0]).doubleValue();
        int trips = (int) orders.countByDriverAndStatus(d, GoStatus.DELIVERED);
        String email = users.findByDriver(d).map(u -> u.getEmail()).orElse(null);
        return new DriverProfile(d.getId(), d.getFirstName() + " " + d.getLastName(), d.getPhoneNumber(), email,
                d.getGoVehicleType(), d.getVehicleNumber(), d.isIndependent(), d.isGoOnline(), avg,
                ((Number) stats[1]).intValue(), trips);
    }

    private Driver currentDriver(Authentication authentication) {
        return users.findByEmailIgnoreCase(authentication.getName())
                .map(u -> u.getDriver())
                .orElseThrow(() -> new ResourceNotFoundException("Driver account not found"));
    }

    private GoOrder driverOrder(Authentication authentication, Long id) {
        Driver driver = currentDriver(authentication);
        return orders.findByIdForUpdate(id)
                .filter(o -> o.getDriver() != null && o.getDriver().getId().equals(driver.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Job not found"));
    }
}
