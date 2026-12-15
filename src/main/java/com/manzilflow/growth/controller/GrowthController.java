package com.manzilflow.growth.controller;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import com.manzilflow.growth.entity.*;
import com.manzilflow.growth.service.GrowthService;
import com.manzilflow.growth.service.GrowthService.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class GrowthController {

    private static final String STAFF = "hasAnyRole('COMPANY_ADMIN','DISPATCHER')";
    private final GrowthService service;

    public GrowthController(GrowthService service) {
        this.service = service;
    }

    record ContactView(Long id, String name, String phone, String email, String pickupAddress,
                       String deliveryAddress, BigDecimal creditLimit) {
        static ContactView of(SavedContact c) {
            return new ContactView(c.getId(), c.getName(), c.getPhone(), c.getEmail(),
                    c.getPickupAddress(), c.getDeliveryAddress(), c.getCreditLimit());
        }
    }
    record ExpenseView(Long id, Long vehicleId, String vehicleNumber, String type,
                       BigDecimal amount, java.time.LocalDate date, String notes) {
        static ExpenseView of(VehicleExpense e) {
            return new ExpenseView(e.getId(), e.getVehicle().getId(),
                    e.getVehicle().getVehicleNumber(), e.getExpenseType(), e.getAmount(),
                    e.getExpenseDate(), e.getNotes());
        }
    }
    record ClaimView(Long id, Long shipmentId, String shipmentNumber, String type,
                     String description, BigDecimal claimedAmount, String status,
                     BigDecimal approvedAmount, String resolutionNote,
                     java.time.Instant createdAt) {
        static ClaimView of(Claim c) {
            return new ClaimView(c.getId(), c.getShipment().getId(),
                    c.getShipment().getShipmentNumber(), c.getClaimType(), c.getDescription(),
                    c.getClaimedAmount(), c.getStatus(), c.getApprovedAmount(),
                    c.getResolutionNote(), c.getCreatedAt());
        }
    }
    record ShiftView(Long id, java.time.Instant startedAt, java.time.Instant endedAt) {
        static ShiftView of(DriverShift s) {
            return new ShiftView(s.getId(), s.getStartedAt(), s.getEndedAt());
        }
    }
    record TripRate(BigDecimal rate) {}

    @GetMapping("/contacts")
    @PreAuthorize(STAFF)
    public List<ContactView> contacts(Authentication auth) {
        return service.contacts(auth).stream().map(ContactView::of).toList();
    }

    @PostMapping("/contacts")
    @PreAuthorize(STAFF)
    public ContactView createContact(Authentication auth, @RequestBody ContactBody body) {
        return ContactView.of(service.saveContact(auth, null, body));
    }

    @PutMapping("/contacts/{id}")
    @PreAuthorize(STAFF)
    public ContactView updateContact(Authentication auth, @PathVariable Long id,
                                     @RequestBody ContactBody body) {
        return ContactView.of(service.saveContact(auth, id, body));
    }

    @DeleteMapping("/contacts/{id}")
    @PreAuthorize(STAFF)
    public ResponseEntity<Void> deleteContact(Authentication auth, @PathVariable Long id) {
        service.deleteContact(auth, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/expenses")
    @org.springframework.transaction.annotation.Transactional
    @PreAuthorize(STAFF)
    public List<ExpenseView> expenses(Authentication auth) {
        return service.expenses(auth).stream().map(ExpenseView::of).toList();
    }

    @PostMapping("/expenses")
    @org.springframework.transaction.annotation.Transactional
    @PreAuthorize(STAFF)
    public ExpenseView addExpense(Authentication auth, @RequestBody ExpenseBody body) {
        return ExpenseView.of(service.addExpense(auth, body));
    }

    @GetMapping("/fleet/profit")
    @PreAuthorize(STAFF)
    public List<VehicleProfit> profit(Authentication auth) {
        return service.vehicleProfit(auth);
    }

    @PostMapping("/shifts/start")
    @PreAuthorize("hasRole('DRIVER')")
    public ShiftView startShift(Authentication auth) {
        return ShiftView.of(service.startShift(auth));
    }

    @PostMapping("/shifts/end")
    @PreAuthorize("hasRole('DRIVER')")
    public ShiftView endShift(Authentication auth) {
        return ShiftView.of(service.endShift(auth));
    }

    @GetMapping("/shifts/current")
    @PreAuthorize("hasRole('DRIVER')")
    public java.util.Map<String, Boolean> onShift(Authentication auth) {
        return java.util.Map.of("onShift", service.onShift(auth));
    }

    @GetMapping("/earnings")
    @PreAuthorize(STAFF)
    public List<DriverEarning> earnings(Authentication auth,
                                        @RequestParam(required = false) String month) {
        return service.earnings(auth, month == null ? YearMonth.now() : YearMonth.parse(month));
    }

    @PutMapping("/earnings/rate")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<Void> tripRate(Authentication auth, @RequestBody TripRate body) {
        service.setTripRate(auth, body.rate());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/statements")
    @PreAuthorize(STAFF)
    public List<Statement> statements(Authentication auth,
                                      @RequestParam(required = false) String month) {
        return service.statements(auth, month == null ? YearMonth.now() : YearMonth.parse(month));
    }

    @GetMapping("/claims")
    @org.springframework.transaction.annotation.Transactional
    @PreAuthorize(STAFF)
    public List<ClaimView> claims(Authentication auth) {
        return service.claims(auth).stream().map(ClaimView::of).toList();
    }

    @PostMapping("/claims")
    @org.springframework.transaction.annotation.Transactional
    @PreAuthorize(STAFF)
    public ClaimView openClaim(Authentication auth, @RequestBody ClaimBody body) {
        return ClaimView.of(service.openClaim(auth, body));
    }

    @PatchMapping("/claims/{id}")
    @org.springframework.transaction.annotation.Transactional
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ClaimView decide(Authentication auth, @PathVariable Long id,
                            @RequestBody ClaimDecision body) {
        return ClaimView.of(service.decideClaim(auth, id, body));
    }

    @PostMapping("/customer/shipments/{id}/rating")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> rate(Authentication auth, @PathVariable Long id,
                                     @RequestBody RatingBody body) {
        service.rate(auth, id, body);
        return ResponseEntity.status(201).build();
    }

    @GetMapping("/ratings")
    @PreAuthorize(STAFF)
    public List<DriverRating> ratings(Authentication auth) {
        return service.driverRatings(auth);
    }

    @GetMapping("/expiries")
    @PreAuthorize(STAFF)
    public List<Expiry> expiries(Authentication auth,
                                 @RequestParam(defaultValue = "30") int days) {
        return service.expiries(auth, Math.min(Math.max(days, 1), 365));
    }
}
