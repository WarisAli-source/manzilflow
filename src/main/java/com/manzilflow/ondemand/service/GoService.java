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

@Service
public class GoService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_CODE_ATTEMPTS = 5;
    /** Statuses in which a driver is busy with a Go job and cannot take another. */
    private static final EnumSet<GoStatus> ACTIVE = EnumSet.of(GoStatus.ASSIGNED, GoStatus.PICKED_UP);

    private final GoOrderRepository orders;
    private final GoFareRuleRepository fares;
    private final CustomerRepository customers;
    private final DriverRepository drivers;
    private final UserRepository users;
    private final GoNotifier notifier;
    private final PlatformInsightsService platformAudit;
    private final com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements;

    public GoService(GoOrderRepository orders, GoFareRuleRepository fares,
                     CustomerRepository customers, DriverRepository drivers,
                     UserRepository users, GoNotifier notifier,
                     PlatformInsightsService platformAudit,
                     com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements) {
        this.orders = orders;
        this.fares = fares;
        this.customers = customers;
        this.drivers = drivers;
        this.users = users;
        this.notifier = notifier;
        this.platformAudit = platformAudit;
        this.settlements = settlements;
    }

    // ---- customer ----

    @Transactional(readOnly = true)
    public List<QuoteLine> quote(QuoteRequest request) {
        BigDecimal km = distance(request.pickupLat(), request.pickupLng(),
                request.dropLat(), request.dropLng());
        return fares.findAll().stream()
                .sorted((a, b) -> a.getBaseFare().compareTo(b.getBaseFare()))
                .map(rule -> new QuoteLine(rule.getVehicleType(), km, fareFor(rule, km)))
                .toList();
    }

    @Transactional
    public OrderResponse create(Authentication authentication, CreateOrderRequest request) {
        Customer customer = currentCustomer(authentication);
        String vehicleType = request.vehicleType().trim().toUpperCase(Locale.ROOT);
        GoFareRule rule = fares.findById(vehicleType)
                .orElseThrow(() -> new IllegalArgumentException("Unknown vehicle type"));
        BigDecimal km = distance(request.pickupLat(), request.pickupLng(),
                request.dropLat(), request.dropLng());
        GoOrder order = new GoOrder();
        order.setCustomer(customer);
        order.setVehicleType(vehicleType);
        order.setPickupAddress(request.pickupAddress().trim());
        order.setPickupLat(request.pickupLat());
        order.setPickupLng(request.pickupLng());
        order.setDropAddress(request.dropAddress().trim());
        order.setDropLat(request.dropLat());
        order.setDropLng(request.dropLng());
        order.setItemDescription(request.itemDescription());
        order.setReceiverName(request.receiverName().trim());
        order.setReceiverPhone(request.receiverPhone().trim());
        order.setDistanceKm(km);
        order.setFare(fareFor(rule, km));
        order.setDeliveryCode(String.format("%06d", RANDOM.nextInt(1_000_000)));
        GoOrder saved = orders.save(order);
        notifier.newOrder(saved);
        // Alert the drivers who could accept this from the job board right
        // now, so their bucket popup has a trigger instead of relying on
        // them polling the board.
        notifier.newOrderAvailable(saved, eligibleDriversFor(saved));
        return forCustomer(saved);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> list(Authentication authentication) {
        Customer customer = currentCustomer(authentication);
        java.util.Map<Long, Object[]> cache = new java.util.HashMap<>();
        return orders.findAllByCustomerOrderByIdDesc(customer).stream()
                .map(o -> forCustomer(o, cache)).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse get(Authentication authentication, Long id) {
        return forCustomer(ownOrder(authentication, id));
    }

    @Transactional
    public OrderResponse cancel(Authentication authentication, Long id, String reason) {
        GoOrder order = ownOrder(authentication, id);
        if (order.getStatus() != GoStatus.REQUESTED && order.getStatus() != GoStatus.ASSIGNED) {
            throw new IllegalArgumentException("This order can no longer be cancelled");
        }
        if (order.getStatus() == GoStatus.ASSIGNED) order.setCancelFee(CANCEL_FEE);
        order.setStatus(GoStatus.CANCELLED);
        order.setCancelledAt(Instant.now());
        order.setCancelReason(reason == null || reason.isBlank() ? "Cancelled by customer" : reason.trim());
        notifier.cancelled(order, true);
        return forCustomer(order);
    }

    @Transactional
    public OrderResponse rate(Authentication authentication, Long id, int rating) {
        // Row lock so two concurrent ratings cannot both pass the
        // already-rated check; the loser re-reads the committed rating.
        GoOrder order = ownOrderForUpdate(authentication, id);
        if (order.getStatus() != GoStatus.DELIVERED) {
            throw new IllegalArgumentException("Only delivered orders can be rated");
        }
        if (order.getRating() != null) {
            throw new DataConflictException("This order is already rated");
        }
        order.setRating(rating);
        return forCustomer(order);
    }

    // ---- super admin ----

    @Transactional(readOnly = true)
    public List<OrderResponse> allOrders() {
        return orders.findAllByOrderByIdDesc().stream()
                .map(o -> OrderResponse.from(o, false)).toList();
    }

    @Transactional(readOnly = true)
    public List<DriverOption> availableDrivers() {
        Set<Long> busy = busyDriverIds();
        return drivers.findAll().stream()
                .filter(d -> d.isActive() && d.getCompany().isActive())
                .map(d -> DriverOption.from(d, busy.contains(d.getId()))).toList();
    }

    /**
     * Super-admin assignment, including reassignment of an order that was
     * already picked up (it goes back to ASSIGNED so the new driver
     * confirms possession by marking pickup again). Offline drivers may
     * still be assigned by the super admin; the online toggle only gates
     * the driver job board. Same-driver, busy, wrong-vehicle and
     * expired-licence targets are rejected instead of silently resetting
     * or double-booking the order.
     */
    @Transactional
    public OrderResponse assign(Long id, Long driverId) {
        GoOrder order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() == GoStatus.DELIVERED || order.getStatus() == GoStatus.CANCELLED) {
            throw new IllegalArgumentException("Finished orders cannot be assigned");
        }
        // Lock the driver row so two concurrent assignments cannot both
        // pass the busy check for the same driver.
        Driver driver = drivers.findByIdForUpdate(driverId)
                .filter(d -> d.isActive() && d.getCompany().isActive())
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        Driver previousDriver = order.getDriver();
        GoStatus previousStatus = order.getStatus();
        if (previousDriver != null && previousDriver.getId().equals(driver.getId())) {
            throw new DataConflictException("This order is already assigned to this driver");
        }
        if (!vehicleMatches(driver, order)) {
            throw new IllegalArgumentException("This order needs a different vehicle");
        }
        if (licenceExpired(driver)) {
            throw new IllegalArgumentException("Cannot assign a driver with an expired license");
        }
        if (orders.existsByDriverAndStatusInAndIdNot(driver, ACTIVE, order.getId())) {
            throw new DataConflictException("Driver already has an active Go delivery");
        }
        order.setDriver(driver);
        order.setStatus(GoStatus.ASSIGNED);
        order.setAssignedAt(Instant.now());
        order.setPickedUpAt(null);
        order.setCodeAttempts(0);
        if (previousStatus == GoStatus.PICKED_UP) {
            // The receiver's code was known while the previous driver held
            // the parcel; rotate it so only the new handover can use it.
            order.setDeliveryCode(newDeliveryCode(order.getDeliveryCode()));
        }
        // Seed the map from the new driver's last known Go location rather
        // than leaving the previous driver's (or no) position on the order.
        order.setDriverLat(driver.getGoLat());
        order.setDriverLng(driver.getGoLng());
        order.setDriverLocationAt(driver.getGoLat() == null ? null : driver.getGoLocationAt());
        platformAudit.audit(previousDriver == null ? "GO_ORDER_ASSIGNED" : "GO_ORDER_REASSIGNED",
                driver.getCompany().getId(),
                "Go order " + order.getId() + " assigned to driver " + driver.getId()
                        + (previousDriver == null ? ""
                                : " (previous driver " + previousDriver.getId() + ")")
                        + "; previous status " + previousStatus);
        if (previousDriver == null) {
            notifier.assigned(order, driver);
        } else {
            notifier.reassigned(order, previousDriver, driver, previousStatus);
        }
        return OrderResponse.from(order, false);
    }

    private String newDeliveryCode(String previousCode) {
        String code;
        do {
            code = String.format("%06d", RANDOM.nextInt(1_000_000));
        } while (code.equals(previousCode));
        return code;
    }

    @Transactional
    public OrderResponse adminCancel(Long id, String reason) {
        GoOrder order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() == GoStatus.DELIVERED || order.getStatus() == GoStatus.CANCELLED) {
            throw new IllegalArgumentException("Finished orders cannot be cancelled");
        }
        order.setStatus(GoStatus.CANCELLED);
        order.setCancelledAt(Instant.now());
        order.setCancelReason(reason == null || reason.isBlank() ? "Cancelled by support" : reason.trim());
        notifier.cancelled(order, false);
        return OrderResponse.from(order, false);
    }

    @Transactional(readOnly = true)
    public List<FareResponse> fareRules() {
        return fares.findAll().stream().map(FareResponse::from)
                .sorted((a, b) -> a.baseFare().compareTo(b.baseFare())).toList();
    }

    @Transactional
    public FareResponse updateFare(String vehicleType, FareRequest request) {
        // Individual zero fields are legitimate pricing shapes (flat fare,
        // distance-only, minimum-only); all three zero would make rides free.
        if (request.baseFare().signum() < 0 || request.perKm().signum() < 0
                || request.minFare().signum() < 0) {
            throw new IllegalArgumentException("Fare values cannot be negative");
        }
        if (request.baseFare().signum() == 0 && request.perKm().signum() == 0
                && request.minFare().signum() == 0) {
            throw new IllegalArgumentException(
                    "At least one fare value must be greater than zero");
        }
        GoFareRule rule = fares.findById(vehicleType.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle type not found"));
        rule.setBaseFare(request.baseFare());
        rule.setPerKm(request.perKm());
        rule.setMinFare(request.minFare());
        if (request.commissionPct() != null) rule.setCommissionPct(request.commissionPct());
        return FareResponse.from(rule);
    }

    // ---- driver ----

    @Transactional(readOnly = true)
    public List<OrderResponse> driverJobs(Authentication authentication) {
        Driver driver = currentDriver(authentication);
        return orders.findAllByDriverAndStatusInOrderByIdDesc(driver, ACTIVE).stream()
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
        order.setDriverLat(request.latitude());
        order.setDriverLng(request.longitude());
        order.setDriverLocationAt(Instant.now());
        Driver me = currentDriver(authentication);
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

    private static final BigDecimal CANCEL_FEE = BigDecimal.valueOf(20);
    private static final BigDecimal NEARBY_KM = BigDecimal.valueOf(15);

    @Transactional
    public DriverProfile setOnline(Authentication authentication, OnlineRequest request) {
        Driver driver = currentDriver(authentication);
        if (request.online() && !driver.isActive()) {
            throw new IllegalArgumentException("Your account is not active");
        }
        driver.setGoOnline(request.online());
        if (request.latitude() != null && request.longitude() != null) {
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
        if (!driver.isGoOnline() || !driver.isActive() || hasActiveJob(driver)) return List.of();
        List<AvailableJob> result = new java.util.ArrayList<>();
        java.util.Map<String, BigDecimal> pcts = new java.util.HashMap<>();
        fares.findAll().forEach(f -> pcts.put(f.getVehicleType(), f.getCommissionPct()));
        List<Driver> online = drivers.findAllByGoOnlineTrue();
        Set<Long> busy = busyDriverIds();
        for (GoOrder o : orders.findTop50ByStatusOrderByIdAsc(GoStatus.REQUESTED)) {
            if (!boardEligible(driver, o)) continue;
            if (!dispatchTurn(driver, o, online, busy)) continue;
            BigDecimal away = pickupDistanceKm(driver, o);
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
        if (!vehicleMatches(driver, order)) {
            throw new IllegalArgumentException("This order needs a different vehicle");
        }
        if (licenceExpired(driver)) {
            throw new IllegalArgumentException("Your driving licence has expired");
        }
        if (hasActiveJob(driver)) {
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
        if (hasActiveJob(driver)) throw new DataConflictException("Finish your current delivery first");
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

    private boolean hasActiveJob(Driver driver) {
        return orders.existsByDriverAndStatusIn(driver, ACTIVE);
    }

    private Set<Long> busyDriverIds() {
        return new HashSet<>(orders.findDriverIdsByStatusIn(ACTIVE));
    }

    private boolean licenceExpired(Driver driver) {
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
    private static final long DISPATCH_STEP_SECONDS = 25;
    private static final int DISPATCH_MAX_RANKS = 5;

    /**
     * Auto-dispatch: the nearest idle driver sees a new request immediately, the next nearest
     * {@value #DISPATCH_STEP_SECONDS} s later, and so on. After the fifth step everyone eligible sees it.
     */
    private boolean dispatchTurn(Driver me, GoOrder order, List<Driver> online, Set<Long> busy) {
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

    private boolean boardEligible(Driver driver, GoOrder order) {
        if (!driver.isGoOnline() || !driver.isActive() || !driver.getCompany().isActive()
                || licenceExpired(driver) || !vehicleMatches(driver, order)) {
            return false;
        }
        BigDecimal away = pickupDistanceKm(driver, order);
        return away == null || away.compareTo(NEARBY_KM) <= 0;
    }

    private BigDecimal pickupDistanceKm(Driver driver, GoOrder order) {
        if (driver.getGoLat() == null || driver.getGoLng() == null) return null;
        return distance(driver.getGoLat(), driver.getGoLng(),
                order.getPickupLat(), order.getPickupLng());
    }

    /** Online, idle drivers who could accept this new open request. */
    private List<Driver> eligibleDriversFor(GoOrder order) {
        Set<Long> busy = busyDriverIds();
        return drivers.findAll().stream()
                .filter(d -> !busy.contains(d.getId()) && boardEligible(d, order))
                .toList();
    }

    private boolean vehicleMatches(Driver driver, GoOrder order) {
        String type = driver.getGoVehicleType();
        return type == null || type.isBlank() || type.equalsIgnoreCase(order.getVehicleType());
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

    // ---- helpers ----

    private OrderResponse forCustomer(GoOrder order) {
        return forCustomer(order, new java.util.HashMap<>());
    }

    private OrderResponse forCustomer(GoOrder order, java.util.Map<Long, Object[]> cache) {
        OrderResponse response = OrderResponse.from(order, true);
        if (order.getDriver() == null) return response;
        Object[] stats = cache.computeIfAbsent(order.getDriver().getId(), id -> orders.ratingStats(order.getDriver()).get(0));
        Double average = stats[0] == null ? null : ((Number) stats[0]).doubleValue();
        return response.withDriverRating(average, ((Number) stats[1]).intValue());
    }

    private BigDecimal distance(BigDecimal pLat, BigDecimal pLng, BigDecimal dLat, BigDecimal dLng) {
        return GoPricing.roadDistanceKm(pLat.doubleValue(), pLng.doubleValue(),
                dLat.doubleValue(), dLng.doubleValue());
    }

    private BigDecimal fareFor(GoFareRule rule, BigDecimal km) {
        return GoPricing.fare(rule.getBaseFare(), rule.getPerKm(), rule.getMinFare(), km);
    }

    private Customer currentCustomer(Authentication authentication) {
        return customers.findByPhoneNumber(authentication.getName())
                .filter(c -> c.isActive() && c.isPhoneVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Customer account not found"));
    }

    private GoOrder ownOrder(Authentication authentication, Long id) {
        Customer customer = currentCustomer(authentication);
        return orders.findById(id)
                .filter(o -> o.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    private GoOrder ownOrderForUpdate(Authentication authentication, Long id) {
        Customer customer = currentCustomer(authentication);
        return orders.findByIdAndCustomerIdForUpdate(id, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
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
