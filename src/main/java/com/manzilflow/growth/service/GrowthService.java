package com.manzilflow.growth.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.company.entity.Company;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.service.CustomerAccountService;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.growth.entity.*;
import com.manzilflow.growth.repository.*;
import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.repository.InvoiceRepository;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.entity.Vehicle;
import com.manzilflow.vehicle.repository.VehicleRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GrowthService {

    public record ContactBody(String name, String phone, String email, String pickupAddress,
                              String deliveryAddress, BigDecimal creditLimit) {}
    public record ExpenseBody(Long vehicleId, String type, BigDecimal amount, LocalDate date,
                              String notes) {}
    public record ClaimBody(Long shipmentId, String type, String description,
                            BigDecimal claimedAmount) {}
    public record ClaimDecision(String status, BigDecimal approvedAmount, String note) {}
    public record RatingBody(int driverStars, int deliveryStars, String comment) {}
    public record VehicleProfit(Long vehicleId, String vehicleNumber, BigDecimal revenue,
                                BigDecimal expenses, BigDecimal profit) {}
    public record DriverEarning(Long driverId, String driverName, long shifts, long hoursWorked,
                                long deliveredTrips, BigDecimal earnings) {}
    public record Statement(String customerPhone, String customerName, long invoices,
                            BigDecimal billed, BigDecimal paid, BigDecimal balance,
                            BigDecimal creditLimit, boolean overLimit) {}
    public record DriverRating(Long driverId, String driverName, double averageDriverStars,
                               double averageDeliveryStars, long ratings) {}
    public record Expiry(String kind, Long id, String name, String field, LocalDate date,
                         long daysLeft) {}

    private static final Set<String> EXPENSE_TYPES = Set.of("FUEL", "SERVICE", "TOLL", "OTHER");
    private static final Set<String> CLAIM_STATUSES = Set.of("APPROVED", "REJECTED", "REFUNDED");

    private final UserRepository users;
    private final SavedContactRepository contacts;
    private final VehicleExpenseRepository expenses;
    private final DriverShiftRepository shifts;
    private final ClaimRepository claims;
    private final ShipmentRatingRepository ratings;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final ShipmentRepository shipments;
    private final InvoiceRepository invoices;
    private final CustomerAccountService customerAccounts;

    public GrowthService(UserRepository users, SavedContactRepository contacts,
                         VehicleExpenseRepository expenses, DriverShiftRepository shifts,
                         ClaimRepository claims, ShipmentRatingRepository ratings,
                         VehicleRepository vehicles, DriverRepository drivers,
                         ShipmentRepository shipments, InvoiceRepository invoices,
                         CustomerAccountService customerAccounts) {
        this.users = users;
        this.contacts = contacts;
        this.expenses = expenses;
        this.shifts = shifts;
        this.claims = claims;
        this.ratings = ratings;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.shipments = shipments;
        this.invoices = invoices;
        this.customerAccounts = customerAccounts;
    }

    // ---- address book ----
    @Transactional(readOnly = true)
    public List<SavedContact> contacts(Authentication auth) {
        return contacts.findAllByCompanyOrderByNameAsc(user(auth).getCompany());
    }

    @Transactional
    public SavedContact saveContact(Authentication auth, Long id, ContactBody body) {
        Company company = user(auth).getCompany();
        SavedContact contact = id == null ? new SavedContact()
                : contacts.findByIdAndCompany(id, company)
                .orElseThrow(() -> new ResourceNotFoundException("Contact not found"));
        if (blank(body.name()) || blank(body.phone())) {
            throw new IllegalArgumentException("Name and phone are required");
        }
        contact.setCompany(company);
        contact.setName(body.name().trim());
        contact.setPhone(body.phone().trim());
        contact.setEmail(blank(body.email()) ? null : body.email().trim());
        contact.setPickupAddress(blank(body.pickupAddress()) ? null : body.pickupAddress().trim());
        contact.setDeliveryAddress(
                blank(body.deliveryAddress()) ? null : body.deliveryAddress().trim());
        if (body.creditLimit() != null && body.creditLimit().signum() < 0) {
            throw new IllegalArgumentException("Credit limit cannot be negative");
        }
        contact.setCreditLimit(body.creditLimit());
        return contacts.save(contact);
    }

    @Transactional
    public void deleteContact(Authentication auth, Long id) {
        contacts.delete(contacts.findByIdAndCompany(id, user(auth).getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Contact not found")));
    }

    // ---- fleet costs ----
    @Transactional(readOnly = true)
    public List<VehicleExpense> expenses(Authentication auth) {
        return expenses.findAllByCompanyOrderByExpenseDateDescIdDesc(user(auth).getCompany());
    }

    @Transactional
    public VehicleExpense addExpense(Authentication auth, ExpenseBody body) {
        Company company = user(auth).getCompany();
        Vehicle vehicle = vehicles.findByIdAndCompany(body.vehicleId(), company)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));
        String type = body.type() == null ? "" : body.type().toUpperCase(Locale.ROOT);
        if (!EXPENSE_TYPES.contains(type)) {
            throw new IllegalArgumentException("Expense type must be FUEL, SERVICE, TOLL or OTHER");
        }
        if (body.amount() == null || body.amount().signum() <= 0 || body.date() == null) {
            throw new IllegalArgumentException("Amount and date are required");
        }
        VehicleExpense expense = new VehicleExpense();
        expense.setCompany(company);
        expense.setVehicle(vehicle);
        expense.setExpenseType(type);
        expense.setAmount(body.amount());
        expense.setExpenseDate(body.date());
        expense.setNotes(blank(body.notes()) ? null : body.notes().trim());
        return expenses.save(expense);
    }

    @Transactional(readOnly = true)
    public List<VehicleProfit> vehicleProfit(Authentication auth) {
        Company company = user(auth).getCompany();
        Map<Long, BigDecimal> spent = expenses.findAllByCompanyOrderByExpenseDateDescIdDesc(company)
                .stream().collect(Collectors.groupingBy(e -> e.getVehicle().getId(),
                        Collectors.reducing(BigDecimal.ZERO, VehicleExpense::getAmount,
                                BigDecimal::add)));
        return vehicles.findAllByCompany(company).stream().map(vehicle -> {
            BigDecimal revenue = invoices.sumTotalByVehicle(company, vehicle);
            BigDecimal cost = spent.getOrDefault(vehicle.getId(), BigDecimal.ZERO);
            return new VehicleProfit(vehicle.getId(), vehicle.getVehicleNumber(), revenue, cost,
                    revenue.subtract(cost));
        }).toList();
    }

    // ---- attendance and earnings ----
    @Transactional
    public DriverShift startShift(Authentication auth) {
        User user = user(auth);
        Driver driver = driverOf(user);
        if (shifts.findFirstByDriverAndEndedAtIsNull(driver).isPresent()) {
            throw new DataConflictException("You already have a shift in progress");
        }
        DriverShift shift = new DriverShift();
        shift.setCompany(user.getCompany());
        shift.setDriver(driver);
        shift.setStartedAt(Instant.now());
        return shifts.save(shift);
    }

    @Transactional
    public DriverShift endShift(Authentication auth) {
        DriverShift shift = shifts.findFirstByDriverAndEndedAtIsNull(driverOf(user(auth)))
                .orElseThrow(() -> new IllegalArgumentException("No shift is in progress"));
        shift.setEndedAt(Instant.now());
        return shifts.save(shift);
    }

    @Transactional(readOnly = true)
    public boolean onShift(Authentication auth) {
        return shifts.findFirstByDriverAndEndedAtIsNull(driverOf(user(auth))).isPresent();
    }

    @Transactional(readOnly = true)
    public List<DriverEarning> earnings(Authentication auth, YearMonth month) {
        Company company = user(auth).getCompany();
        Instant start = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<DriverShift> monthShifts = shifts.findAllByCompanyOrderByStartedAtDesc(company)
                .stream().filter(s -> !s.getStartedAt().isBefore(start)
                        && s.getStartedAt().isBefore(end)).toList();
        BigDecimal rate = company.getDriverTripRate() == null
                ? BigDecimal.ZERO : company.getDriverTripRate();
        return drivers.findAllByCompany(company).stream().map(driver -> {
            List<DriverShift> own = monthShifts.stream()
                    .filter(s -> s.getDriver().getId().equals(driver.getId())).toList();
            long seconds = own.stream().filter(s -> s.getEndedAt() != null)
                    .mapToLong(s -> s.getEndedAt().getEpochSecond()
                            - s.getStartedAt().getEpochSecond()).sum();
            long trips = shipments
                    .countByCompanyAndAssignedDriverAndStatusAndUpdatedAtGreaterThanEqualAndUpdatedAtLessThan(
                            company, driver, ShipmentStatus.DELIVERED, start, end);
            return new DriverEarning(driver.getId(),
                    driver.getFirstName() + " " + driver.getLastName(), own.size(),
                    seconds / 3600, trips, rate.multiply(BigDecimal.valueOf(trips)));
        }).toList();
    }

    // ---- statements ----
    @Transactional(readOnly = true)
    public List<Statement> statements(Authentication auth, YearMonth month) {
        Company company = user(auth).getCompany();
        Map<String, SavedContact> byPhone = contacts.findAllByCompanyOrderByNameAsc(company)
                .stream().collect(Collectors.toMap(SavedContact::getPhone, c -> c, (a, b) -> a));
        Map<String, List<Invoice>> grouped = invoices
                .findAllByCompanyAndInvoiceDateBetween(company, month.atDay(1), month.atEndOfMonth())
                .stream().collect(Collectors.groupingBy(i -> i.getShipment().getCustomerPhone()));
        return grouped.entrySet().stream().map(entry -> {
            List<Invoice> list = entry.getValue();
            BigDecimal billed = list.stream().map(Invoice::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal paid = list.stream()
                    .filter(i -> i.getPaymentStatus() == com.manzilflow.invoice.entity.PaymentStatus.PAID)
                    .map(Invoice::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            SavedContact contact = byPhone.get(entry.getKey());
            BigDecimal limit = contact == null ? null : contact.getCreditLimit();
            BigDecimal balance = billed.subtract(paid);
            return new Statement(entry.getKey(), list.getFirst().getShipment().getCustomerName(),
                    list.size(), billed, paid, balance, limit,
                    limit != null && balance.compareTo(limit) > 0);
        }).sorted(Comparator.comparing(Statement::balance).reversed()).toList();
    }

    // ---- claims ----
    @Transactional(readOnly = true)
    public List<Claim> claims(Authentication auth) {
        return claims.findAllByCompanyOrderByCreatedAtDesc(user(auth).getCompany());
    }

    @Transactional
    public Claim openClaim(Authentication auth, ClaimBody body) {
        User user = user(auth);
        Shipment shipment = shipments.findByIdAndCompany(body.shipmentId(), user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        String type = body.type() == null ? "" : body.type().toUpperCase(Locale.ROOT);
        if (!type.equals("DAMAGE") && !type.equals("LOSS")) {
            throw new IllegalArgumentException("Claim type must be DAMAGE or LOSS");
        }
        if (blank(body.description()) || body.claimedAmount() == null
                || body.claimedAmount().signum() <= 0) {
            throw new IllegalArgumentException("Description and a positive amount are required");
        }
        Claim claim = new Claim();
        claim.setCompany(user.getCompany());
        claim.setShipment(shipment);
        claim.setClaimType(type);
        claim.setDescription(body.description().trim());
        claim.setClaimedAmount(body.claimedAmount());
        claim.setStatus("OPEN");
        return claims.save(claim);
    }

    @Transactional
    public Claim decideClaim(Authentication auth, Long id, ClaimDecision body) {
        Claim claim = claims.findByIdAndCompany(id, user(auth).getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Claim not found"));
        String status = body.status() == null ? "" : body.status().toUpperCase(Locale.ROOT);
        if (!CLAIM_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status must be APPROVED, REJECTED or REFUNDED");
        }
        boolean allowed = switch (claim.getStatus()) {
            case "OPEN" -> !status.equals("REFUNDED");
            case "APPROVED" -> status.equals("REFUNDED");
            default -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException(
                    "A " + claim.getStatus() + " claim cannot move to " + status);
        }
        if (status.equals("APPROVED")) {
            if (body.approvedAmount() == null || body.approvedAmount().signum() <= 0
                    || body.approvedAmount().compareTo(claim.getClaimedAmount()) > 0) {
                throw new IllegalArgumentException(
                        "Approved amount must be above zero and not exceed the claim");
            }
            claim.setApprovedAmount(body.approvedAmount());
        }
        claim.setStatus(status);
        if (!blank(body.note())) {
            claim.setResolutionNote(body.note().trim());
        }
        return claims.save(claim);
    }

    // ---- ratings ----
    @Transactional
    public ShipmentRating rate(Authentication auth, Long shipmentId, RatingBody body) {
        Customer customer = customerAccounts.currentCustomer(auth);
        Shipment shipment = shipments.findByIdAndCustomer_Id(shipmentId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (shipment.getStatus() != ShipmentStatus.DELIVERED) {
            throw new IllegalArgumentException("You can rate a shipment after it is delivered");
        }
        if (ratings.existsByShipment(shipment)) {
            throw new DataConflictException("This shipment is already rated");
        }
        if (body.driverStars() < 1 || body.driverStars() > 5
                || body.deliveryStars() < 1 || body.deliveryStars() > 5) {
            throw new IllegalArgumentException("Stars must be between 1 and 5");
        }
        ShipmentRating rating = new ShipmentRating();
        rating.setCompany(shipment.getCompany());
        rating.setShipment(shipment);
        rating.setDriver(shipment.getAssignedDriver());
        rating.setDriverStars(body.driverStars());
        rating.setDeliveryStars(body.deliveryStars());
        rating.setComment(blank(body.comment()) ? null : body.comment().trim());
        return ratings.save(rating);
    }

    @Transactional(readOnly = true)
    public List<DriverRating> driverRatings(Authentication auth) {
        Company company = user(auth).getCompany();
        return ratings.findAllByCompanyOrderByCreatedAtDesc(company).stream()
                .filter(r -> r.getDriver() != null)
                .collect(Collectors.groupingBy(r -> r.getDriver())).values().stream().map(list -> {
                    Driver driver = list.getFirst().getDriver();
                    return new DriverRating(driver.getId(),
                            driver.getFirstName() + " " + driver.getLastName(),
                            list.stream().mapToInt(ShipmentRating::getDriverStars).average().orElse(0),
                            list.stream().mapToInt(ShipmentRating::getDeliveryStars).average().orElse(0),
                            list.size());
                }).toList();
    }

    // ---- expiries ----
    @Transactional(readOnly = true)
    public List<Expiry> expiries(Company company, int withinDays) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate limit = today.plusDays(withinDays);
        List<Expiry> result = new ArrayList<>();
        drivers.findAllByCompany(company).stream().filter(Driver::isActive)
                .filter(d -> !d.getLicenseExpiryDate().isAfter(limit))
                .forEach(d -> result.add(new Expiry("DRIVER", d.getId(),
                        d.getFirstName() + " " + d.getLastName(), "Licence",
                        d.getLicenseExpiryDate(),
                        java.time.temporal.ChronoUnit.DAYS.between(today, d.getLicenseExpiryDate()))));
        vehicles.findAllByCompany(company).stream().filter(Vehicle::isActive)
                .filter(v -> !v.getInsuranceExpiryDate().isAfter(limit))
                .forEach(v -> result.add(new Expiry("VEHICLE", v.getId(), v.getVehicleNumber(),
                        "Insurance", v.getInsuranceExpiryDate(),
                        java.time.temporal.ChronoUnit.DAYS.between(today, v.getInsuranceExpiryDate()))));
        result.sort(Comparator.comparingLong(Expiry::daysLeft));
        return result;
    }

    @Transactional(readOnly = true)
    public List<Expiry> expiries(Authentication auth, int withinDays) {
        return expiries(user(auth).getCompany(), withinDays);
    }

    @Transactional
    public void setTripRate(Authentication auth, BigDecimal rate) {
        if (rate != null && rate.signum() < 0) {
            throw new IllegalArgumentException("Rate cannot be negative");
        }
        user(auth).getCompany().setDriverTripRate(rate);
    }

    private Driver driverOf(User user) {
        if (user.getRole() != Role.DRIVER || user.getDriver() == null) {
            throw new AccessDeniedException("Only drivers can use shifts");
        }
        return user.getDriver();
    }

    private User user(Authentication auth) {
        return users.findByEmailIgnoreCase(auth.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
