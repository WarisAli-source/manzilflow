package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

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
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_CODE_ATTEMPTS = 5;

    private final GoOrderRepository orders;
    private final GoFareRuleRepository fares;
    private final CustomerRepository customers;
    private final DriverRepository drivers;
    private final UserRepository users;
    private final GoNotifier notifier;

    public GoService(GoOrderRepository orders, GoFareRuleRepository fares,
                     CustomerRepository customers, DriverRepository drivers,
                     UserRepository users, GoNotifier notifier) {
        this.orders = orders;
        this.fares = fares;
        this.customers = customers;
        this.drivers = drivers;
        this.users = users;
        this.notifier = notifier;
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
        return OrderResponse.from(saved, true);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> list(Authentication authentication) {
        Customer customer = currentCustomer(authentication);
        return orders.findAllByCustomerOrderByIdDesc(customer).stream()
                .map(o -> OrderResponse.from(o, true)).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse get(Authentication authentication, Long id) {
        return OrderResponse.from(ownOrder(authentication, id), true);
    }

    @Transactional
    public OrderResponse cancel(Authentication authentication, Long id, String reason) {
        GoOrder order = ownOrder(authentication, id);
        if (order.getStatus() != GoStatus.REQUESTED && order.getStatus() != GoStatus.ASSIGNED) {
            throw new IllegalArgumentException("This order can no longer be cancelled");
        }
        order.setStatus(GoStatus.CANCELLED);
        order.setCancelledAt(Instant.now());
        order.setCancelReason(reason == null || reason.isBlank() ? "Cancelled by customer" : reason.trim());
        notifier.cancelled(order, true);
        return OrderResponse.from(order, true);
    }

    @Transactional
    public OrderResponse rate(Authentication authentication, Long id, int rating) {
        GoOrder order = ownOrder(authentication, id);
        if (order.getStatus() != GoStatus.DELIVERED) {
            throw new IllegalArgumentException("Only delivered orders can be rated");
        }
        order.setRating(rating);
        return OrderResponse.from(order, true);
    }

    // ---- super admin ----

    @Transactional(readOnly = true)
    public List<OrderResponse> allOrders() {
        return orders.findAllByOrderByIdDesc().stream()
                .map(o -> OrderResponse.from(o, false)).toList();
    }

    @Transactional(readOnly = true)
    public List<DriverOption> availableDrivers() {
        return drivers.findAll().stream()
                .filter(d -> d.isActive() && d.getCompany().isActive())
                .map(DriverOption::from).toList();
    }

    @Transactional
    public OrderResponse assign(Long id, Long driverId) {
        GoOrder order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() == GoStatus.DELIVERED || order.getStatus() == GoStatus.CANCELLED) {
            throw new IllegalArgumentException("Finished orders cannot be assigned");
        }
        Driver driver = drivers.findById(driverId)
                .filter(d -> d.isActive() && d.getCompany().isActive())
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        order.setDriver(driver);
        order.setStatus(GoStatus.ASSIGNED);
        order.setAssignedAt(Instant.now());
        order.setPickedUpAt(null);
        order.setCodeAttempts(0);
        order.setDriverLat(null);
        order.setDriverLng(null);
        order.setDriverLocationAt(null);
        notifier.assigned(order, driver);
        return OrderResponse.from(order, false);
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
        GoFareRule rule = fares.findById(vehicleType.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle type not found"));
        rule.setBaseFare(request.baseFare());
        rule.setPerKm(request.perKm());
        rule.setMinFare(request.minFare());
        return FareResponse.from(rule);
    }

    // ---- driver ----

    @Transactional(readOnly = true)
    public List<OrderResponse> driverJobs(Authentication authentication) {
        Driver driver = currentDriver(authentication);
        return orders.findAllByDriverAndStatusInOrderByIdDesc(driver,
                        EnumSet.of(GoStatus.ASSIGNED, GoStatus.PICKED_UP)).stream()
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
        notifier.delivered(order);
        return OrderResponse.from(order, false);
    }

    // ---- helpers ----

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
