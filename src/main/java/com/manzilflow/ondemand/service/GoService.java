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
import com.manzilflow.ondemand.entity.GoStop;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoFareRuleRepository;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import com.manzilflow.platform.service.PlatformInsightsService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final BigDecimal CANCEL_FEE = BigDecimal.valueOf(20);
    private final GoOrderRepository orders;
    private final GoFareRuleRepository fares;
    private final CustomerRepository customers;
    private final DriverRepository drivers;
    private final GoNotifier notifier;
    private final PlatformInsightsService platformAudit;
    private final GoDispatchPolicy policy;
    private final GoPromoService promoService;
    private final GoSurgeService surgeService;

    public GoService(GoOrderRepository orders, GoFareRuleRepository fares,
                     CustomerRepository customers, DriverRepository drivers,
                     GoNotifier notifier, PlatformInsightsService platformAudit,
                     GoDispatchPolicy policy, GoPromoService promoService, GoSurgeService surgeService) {
        this.orders = orders;
        this.fares = fares;
        this.customers = customers;
        this.drivers = drivers;
        this.notifier = notifier;
        this.platformAudit = platformAudit;
        this.policy = policy;
        this.promoService = promoService;
        this.surgeService = surgeService;
    }

    // ---- customer ----

    @Transactional(readOnly = true)
    public List<QuoteLine> quote(QuoteRequest request) {
        BigDecimal km = routeDistance(request.pickupLat(), request.pickupLng(), request.stops(), request.dropLat(), request.dropLng());
        BigDecimal surge = surgeService.multiplier();
        return fares.findAll().stream()
                .sorted((a, b) -> a.getBaseFare().compareTo(b.getBaseFare()))
                .map(rule -> new QuoteLine(rule.getVehicleType(), km, surged(fareFor(rule, km), surge), surge))
                .toList();
    }

    @Transactional
    public OrderResponse create(Authentication authentication, CreateOrderRequest request) {
        Customer customer = currentCustomer(authentication);
        String vehicleType = request.vehicleType().trim().toUpperCase(Locale.ROOT);
        GoFareRule rule = fares.findById(vehicleType)
                .orElseThrow(() -> new IllegalArgumentException("Unknown vehicle type"));
        BigDecimal km = routeDistance(request.pickupLat(), request.pickupLng(), request.stops(), request.dropLat(), request.dropLng());
        GoOrder order = new GoOrder();
        order.setCustomer(customer);
        order.setVehicleType(vehicleType);
        order.setPickupAddress(request.pickupAddress().trim());
        order.setPickupLat(request.pickupLat());
        order.setPickupLng(request.pickupLng());
        order.setDropAddress(request.dropAddress().trim());
        order.setDropLat(request.dropLat());
        order.setDropLng(request.dropLng());
        if (request.stops() != null) {
            order.getStops().addAll(request.stops().stream()
                    .map(stop -> new GoStop(stop.address().trim(), stop.latitude(), stop.longitude())).toList());
        }
        order.setItemDescription(request.itemDescription());
        order.setReceiverName(request.receiverName().trim());
        order.setReceiverPhone(request.receiverPhone().trim());
        order.setDistanceKm(km);
        BigDecimal fare = surged(fareFor(rule, km), surgeService.multiplier());
        if (request.scheduledFor() != null) {
            Instant when = request.scheduledFor();
            if (when.isBefore(Instant.now().plusSeconds(30 * 60)) || when.isAfter(Instant.now().plusSeconds(7L * 24 * 3600))) {
                throw new IllegalArgumentException("Schedule between 30 minutes and 7 days from now");
            }
            order.setScheduledFor(when);
            fare = fareFor(rule, km); // scheduled bookings are not surged
        }
        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            BigDecimal discount = promoService.redeem(request.promoCode(), fare);
            order.setDiscount(discount);
            fare = fare.subtract(discount);
        }
        order.setFare(fare);
        order.setDeliveryCode(String.format("%06d", RANDOM.nextInt(1_000_000)));
        GoOrder saved = orders.save(order);
        notifier.newOrder(saved);
        // Alert the drivers who could accept this from the job board right
        // now, so their bucket popup has a trigger instead of relying on
        // them polling the board.
        if (saved.getScheduledFor() == null) notifier.newOrderAvailable(saved, policy.eligibleDriversFor(saved));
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
    public Page<OrderResponse> allOrders(Pageable pageable) {
        return orders.findAllByOrderByIdDesc(pageable).map(o -> OrderResponse.from(o, false));
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> allOrders(String search, Pageable pageable) {
        String term = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return orders.findAll(pageable).map(o -> OrderResponse.from(o, false));
        org.springframework.data.jpa.domain.Specification<GoOrder> spec = (root, query, cb) -> {
            String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            java.util.List<jakarta.persistence.criteria.Predicate> any = new java.util.ArrayList<>();
            for (String field : new String[] {"pickupAddress", "dropAddress", "receiverName", "receiverPhone", "vehicleType"}) {
                any.add(cb.like(cb.lower(root.<String>get(field)), like, '\\'));
            }
            any.add(cb.like(cb.lower(root.get("status").as(String.class)), like, '\\'));
            if (term.matches("\\d{1,18}")) any.add(cb.equal(root.get("id"), Long.parseLong(term)));
            return cb.or(any.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return orders.findAll(spec, pageable).map(o -> OrderResponse.from(o, false));
    }

    @Transactional(readOnly = true)
    public List<DriverOption> availableDrivers() {
        Set<Long> busy = policy.busyDriverIds();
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
        if (!policy.vehicleMatches(driver, order)) {
            throw new IllegalArgumentException("This order needs a different vehicle");
        }
        if (policy.licenceExpired(driver)) {
            throw new IllegalArgumentException("Cannot assign a driver with an expired license");
        }
        if (orders.existsByDriverAndStatusInAndIdNot(driver, GoDispatchPolicy.ACTIVE, order.getId())) {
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

    private BigDecimal routeDistance(BigDecimal pLat, BigDecimal pLng, List<StopRequest> stops, BigDecimal dLat, BigDecimal dLng) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal fromLat = pLat;
        BigDecimal fromLng = pLng;
        if (stops != null) {
            for (StopRequest stop : stops) {
                total = total.add(distance(fromLat, fromLng, stop.latitude(), stop.longitude()));
                fromLat = stop.latitude();
                fromLng = stop.longitude();
            }
        }
        return total.add(distance(fromLat, fromLng, dLat, dLng)).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private BigDecimal distance(BigDecimal pLat, BigDecimal pLng, BigDecimal dLat, BigDecimal dLng) {
        return GoPricing.roadDistanceKm(pLat.doubleValue(), pLng.doubleValue(),
                dLat.doubleValue(), dLng.doubleValue());
    }

    private BigDecimal surged(BigDecimal fare, BigDecimal multiplier) {
        return multiplier.compareTo(BigDecimal.ONE) == 0 ? fare : fare.multiply(multiplier).setScale(2, java.math.RoundingMode.HALF_UP);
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

}
