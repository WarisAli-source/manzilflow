package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.ondemand.dto.GoPeopleDtos.*;
import com.manzilflow.ondemand.entity.GoCustomerProfile;
import com.manzilflow.ondemand.entity.GoDriverApplication;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoCustomerProfileRepository;
import com.manzilflow.ondemand.repository.GoDriverApplicationRepository;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Super admin view of Go customers and driver activity. */
@Service
public class GoPeopleService {

    private final CustomerRepository customers;
    private final GoCustomerProfileRepository profiles;
    private final GoOrderRepository orders;
    private final GoDriverApplicationRepository applications;
    private final DriverRepository drivers;
    private final com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements;

    public GoPeopleService(CustomerRepository customers, GoCustomerProfileRepository profiles, GoOrderRepository orders,
                           GoDriverApplicationRepository applications, DriverRepository drivers,
                           com.manzilflow.ondemand.repository.GoDriverSettlementRepository settlements) {
        this.customers = customers;
        this.profiles = profiles;
        this.orders = orders;
        this.applications = applications;
        this.drivers = drivers;
        this.settlements = settlements;
    }

    @Transactional(readOnly = true)
    public List<CustomerRow> customers(String query) {
        Map<Long, String> names = new HashMap<>();
        profiles.findAll().forEach(p -> names.put(p.getCustomerId(), p.getFullName()));
        Map<Long, List<GoOrder>> byCustomer = new HashMap<>();
        orders.findAllByOrderByIdDesc().forEach(o -> byCustomer.computeIfAbsent(o.getCustomer().getId(), k -> new java.util.ArrayList<>()).add(o));
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return customers.findAll().stream()
                .filter(Customer::isPhoneVerified)
                .map(c -> row(c, names.get(c.getId()), byCustomer.getOrDefault(c.getId(), List.of())))
                .filter(r -> q.isEmpty() || contains(r.phoneNumber(), q) || contains(r.email(), q) || contains(r.name(), q))
                .sorted((a, b) -> b.joinedAt().compareTo(a.joinedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OrderRow> customerOrders(Long customerId) {
        Customer customer = customers.findById(customerId).orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        return orders.findAllByCustomerOrderByIdDesc(customer).stream().map(GoPeopleService::orderRow).toList();
    }

    @Transactional
    public CustomerRow setBlocked(Long customerId, boolean blocked) {
        Customer customer = customers.findById(customerId).orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        customer.setActive(!blocked);
        String name = profiles.findByCustomerId(customerId).map(GoCustomerProfile::getFullName).orElse(null);
        return row(customer, name, orders.findAllByCustomerOrderByIdDesc(customer));
    }

    @Transactional(readOnly = true)
    public DriverActivity driverActivity(Long applicationId) {
        GoDriverApplication app = applications.findById(applicationId).orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        if (app.getDriverId() == null) return new DriverActivity(0, 0, 0, BigDecimal.ZERO, null, 0, null, List.of(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of());
        Driver driver = drivers.findById(app.getDriverId()).orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        List<GoOrder> list = orders.findAllByDriverOrderByIdDesc(driver);
        BigDecimal earnings = BigDecimal.ZERO, commission = BigDecimal.ZERO;
        int delivered = 0, cancelled = 0, ratings = 0, ratingSum = 0;
        for (GoOrder o : list) {
            if (o.getStatus() == GoStatus.DELIVERED) { delivered++; earnings = earnings.add(o.getFare()); if (o.getCommission() != null) commission = commission.add(o.getCommission()); }
            if (o.getStatus() == GoStatus.CANCELLED) cancelled++;
            if (o.getRating() != null) { ratings++; ratingSum += o.getRating(); }
        }
        var rows = settlements.findByDriverIdOrderByIdDesc(driver.getId()).stream()
                .map(x -> new com.manzilflow.ondemand.dto.GoDtos.SettlementRow(x.getId(), x.getAmount(), x.getReference(), x.getNote(), x.getCreatedAt())).toList();
        BigDecimal settled = rows.stream().map(com.manzilflow.ondemand.dto.GoDtos.SettlementRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DriverActivity(list.size(), delivered, cancelled, earnings, ratings == 0 ? null : (double) ratingSum / ratings,
                ratings, list.isEmpty() ? null : list.get(0).getCreatedAt(), list.stream().limit(15).map(GoPeopleService::orderRow).toList(),
                commission, settled, commission.subtract(settled), rows);
    }

    @Transactional
    public DriverActivity recordSettlement(Long applicationId, SettlementRequest request) {
        GoDriverApplication app = applications.findById(applicationId).orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        if (app.getDriverId() == null) throw new IllegalArgumentException("This driver is not approved yet.");
        // Lock the driver row so concurrent settlements serialise: the due
        // amount is computed and checked under the lock, so two settlements
        // that each fit the due cannot both land and over-settle.
        drivers.findByIdForUpdate(app.getDriverId())
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        if (request.amount().compareTo(driverActivity(applicationId).due()) > 0) {
            throw new IllegalArgumentException("Settlement exceeds the commission due");
        }
        com.manzilflow.ondemand.entity.GoDriverSettlement entry = new com.manzilflow.ondemand.entity.GoDriverSettlement();
        entry.setDriverId(app.getDriverId());
        entry.setAmount(request.amount());
        entry.setReference(request.reference() == null || request.reference().isBlank() ? null : request.reference().trim());
        entry.setNote(request.note() == null || request.note().isBlank() ? null : request.note().trim());
        settlements.save(entry);
        settlements.flush();
        return driverActivity(applicationId);
    }

    private static CustomerRow row(Customer c, String name, List<GoOrder> list) {
        int delivered = 0;
        BigDecimal spent = BigDecimal.ZERO;
        for (GoOrder o : list) if (o.getStatus() == GoStatus.DELIVERED) { delivered++; spent = spent.add(o.getFare()); }
        return new CustomerRow(c.getId(), c.getPhoneNumber(), c.getEmail(), name, c.isActive(), list.size(), delivered, spent, c.getCreatedAt());
    }

    private static OrderRow orderRow(GoOrder o) {
        String driverName = o.getDriver() == null ? null : o.getDriver().getFirstName() + " " + o.getDriver().getLastName();
        return new OrderRow(o.getId(), o.getStatus().name(), o.getVehicleType(), o.getPickupAddress(), o.getDropAddress(),
                o.getFare(), driverName, o.getRating(), o.getCreatedAt(), o.getDeliveredAt());
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }
}
