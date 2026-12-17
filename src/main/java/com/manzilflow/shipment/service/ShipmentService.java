package com.manzilflow.shipment.service;


import com.manzilflow.shipment.dto.request.AssignShipmentRequest;
import com.manzilflow.shipment.dto.request.CreateShipmentRequest;
import com.manzilflow.shipment.dto.request.UpdateShipmentStatusRequest;
import com.manzilflow.shipment.dto.response.ShipmentResponse;
import com.manzilflow.shipment.dto.response.ShipmentTrackingResponse;
import com.manzilflow.shipment.dto.response.ShipmentAssignmentHistoryResponse;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.entity.ShipmentStatusHistory;
import com.manzilflow.shipment.entity.ShipmentAssignmentHistory;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.shipment.repository.ShipmentStatusHistoryRepository;
import com.manzilflow.shipment.repository.ShipmentAssignmentHistoryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.manzilflow.company.entity.Company;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.entity.Vehicle;
import com.manzilflow.vehicle.repository.VehicleRepository;
import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.customer.entity.ShipmentDeliveryException;
import com.manzilflow.customer.repository.ShipmentDeliveryExceptionRepository;
import com.manzilflow.customer.service.CustomerDeliveryOtpService;
import com.manzilflow.customer.service.CustomerAccountService;
import com.manzilflow.customer.service.InvalidDeliveryOtpException;
import com.manzilflow.document.entity.DocumentType;
import com.manzilflow.document.repository.DocumentRepository;
import com.manzilflow.shipment.dto.request.DeliveryExceptionRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;

@Service
public class ShipmentService {

    private static final Map<ShipmentStatus, Set<ShipmentStatus>> ALLOWED_TRANSITIONS = Map.of(
            ShipmentStatus.CREATED, Set.of(ShipmentStatus.CANCELLED),
            ShipmentStatus.ASSIGNED, Set.of(ShipmentStatus.ACCEPTED, ShipmentStatus.CANCELLED),
            ShipmentStatus.ACCEPTED, Set.of(ShipmentStatus.PICKED_UP, ShipmentStatus.CANCELLED),
            ShipmentStatus.PICKED_UP, Set.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.CANCELLED),
            ShipmentStatus.IN_TRANSIT,
            Set.of(ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.CANCELLED),
            ShipmentStatus.OUT_FOR_DELIVERY, Set.of(ShipmentStatus.DELIVERED,
                    ShipmentStatus.CANCELLED),
            ShipmentStatus.DELIVERED, Set.of(),
            ShipmentStatus.CANCELLED, Set.of()
    );

    private final ShipmentRepository shipmentRepository;
    private final ShipmentStatusHistoryRepository historyRepository;
    private final ShipmentAssignmentHistoryRepository assignmentHistoryRepository;
    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final ShipmentNumberGenerator shipmentNumberGenerator;
    private final ApplicationEventPublisher eventPublisher;
    private final CustomerDeliveryOtpService deliveryOtpService;
    private final CustomerAccountService customerAccountService;
    private final DocumentRepository documentRepository;
    private final ShipmentDeliveryExceptionRepository deliveryExceptionRepository;
    private final InAppNotificationService inAppNotificationService;

    public ShipmentService(ShipmentRepository shipmentRepository,
                           ShipmentStatusHistoryRepository historyRepository,
                           ShipmentAssignmentHistoryRepository assignmentHistoryRepository,
                           DriverRepository driverRepository,
                           VehicleRepository vehicleRepository,
                           UserRepository userRepository,
                           ShipmentNumberGenerator shipmentNumberGenerator,
                           ApplicationEventPublisher eventPublisher,
                           CustomerDeliveryOtpService deliveryOtpService,
                           CustomerAccountService customerAccountService,
                           DocumentRepository documentRepository,
                           ShipmentDeliveryExceptionRepository deliveryExceptionRepository,
                           InAppNotificationService inAppNotificationService) {
        this.shipmentRepository = shipmentRepository;
        this.historyRepository = historyRepository;
        this.assignmentHistoryRepository = assignmentHistoryRepository;
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.shipmentNumberGenerator = shipmentNumberGenerator;
        this.eventPublisher = eventPublisher;
        this.deliveryOtpService = deliveryOtpService;
        this.customerAccountService = customerAccountService;
        this.documentRepository = documentRepository;
        this.deliveryExceptionRepository = deliveryExceptionRepository;
        this.inAppNotificationService = inAppNotificationService;
    }

    @Transactional(readOnly = true)
    public Page<ShipmentResponse> list(Authentication authentication, ShipmentStatus status,
                                        LocalDate fromDate, LocalDate toDate, Long driverId,
                                        Long vehicleId, int page, int size, String sortBy,
                                        String direction) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Page must be non-negative and size must be 1-100");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate must not be after toDate");
        }
        Set<String> sortableFields = Set.of(
                "createdAt", "shipmentNumber", "status", "estimatedDeliveryDate");
        if (!sortableFields.contains(sortBy)) {
            throw new IllegalArgumentException("Unsupported shipment sort field");
        }
        Sort.Direction sortDirection;
        try {
            sortDirection = Sort.Direction.fromString(direction);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Sort direction must be asc or desc");
        }

        User user = currentUser(authentication);
        if (user.getRole() == Role.DRIVER) {
            if (user.getDriver() == null || !user.getDriver().isActive()) {
                return Page.empty(PageRequest.of(page, size));
            }
            if (driverId != null && !driverId.equals(user.getDriver().getId())) {
                throw new AccessDeniedException("Drivers can only filter their own shipments");
            }
            driverId = user.getDriver().getId();
        }
        Instant startAt = fromDate == null ? null : fromDate.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant endAt = toDate == null ? null
                : toDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
        Long selectedDriverId = driverId;
        Specification<Shipment> specification = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.equal(root.get("company"), user.getCompany()));
            if (status != null) {
                predicates.add(criteriaBuilder.equal(root.get("status"), status));
            }
            if (startAt != null) {
                predicates.add(criteriaBuilder.greaterThanOrEqualTo(
                        root.get("createdAt"), startAt));
            }
            if (endAt != null) {
                predicates.add(criteriaBuilder.lessThan(root.get("createdAt"), endAt));
            }
            if (selectedDriverId != null) {
                predicates.add(criteriaBuilder.equal(
                        root.get("assignedDriver").get("id"), selectedDriverId));
            }
            if (vehicleId != null) {
                predicates.add(criteriaBuilder.equal(
                        root.get("assignedVehicle").get("id"), vehicleId));
            }
            return criteriaBuilder.and(predicates.toArray(Predicate[]::new));
        };
        return shipmentRepository.findAll(specification, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ShipmentResponse get(Authentication authentication, Long id) {
        User user = currentUser(authentication);
        Shipment shipment = findForCompany(id, user.getCompany());
        verifyDriverAssignment(user, shipment);
        return toResponse(shipment);
    }

    @Transactional(readOnly = true)
    public List<ShipmentAssignmentHistoryResponse> assignmentHistory(
            Authentication authentication, Long id) {
        User user = currentUser(authentication);
        Shipment shipment = findForCompany(id, user.getCompany());
        verifyDriverAssignment(user, shipment);
        return assignmentHistoryRepository
                .findAllByShipmentOrderByChangedAtDescIdDesc(shipment).stream()
                .map(ShipmentAssignmentHistoryResponse::from)
                .toList();
    }

    @Transactional
    public ShipmentResponse create(Authentication authentication,
                                   CreateShipmentRequest request) {
        User user = currentUser(authentication);
        Company planCompany = user.getCompany();
        if (planCompany.getMaxShipmentsPerMonth() != null) {
            Instant monthStart = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1)
                    .atStartOfDay().toInstant(ZoneOffset.UTC);
            if (shipmentRepository.countByCompanyAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                    planCompany, monthStart, Instant.now().plusSeconds(60))
                    >= planCompany.getMaxShipmentsPerMonth()) {
                throw new DataConflictException("Your plan allows "
                        + planCompany.getMaxShipmentsPerMonth()
                        + " shipments a month. Ask ManzilFlow to upgrade your plan.");
            }
        }
        Shipment shipment = new Shipment();
        shipment.setShipmentNumber(shipmentNumberGenerator.next());
        shipment.setCustomerName(request.customerName().trim());
        shipment.setCustomerPhone(request.customerPhone().trim());
        shipment.setCustomerEmail(trimToNull(request.customerEmail()));
        shipment.setPickupAddress(request.pickupAddress().trim());
        shipment.setDeliveryAddress(request.deliveryAddress().trim());
        shipment.setWeight(request.weight());
        shipment.setDescription(trimToNull(request.description()));
        shipment.setEstimatedDeliveryDate(request.estimatedDeliveryDate());
        shipment.setStatus(ShipmentStatus.CREATED);
        shipment.setCompany(user.getCompany());
        shipment.setCreatedByUser(user);
        shipment = shipmentRepository.save(shipment);
        customerAccountService.autoLinkNewShipment(shipment, user);
        recordStatus(shipment, null, ShipmentStatus.CREATED, request.remarks(), user);
        publishShipmentNotification(shipment, "shipment-created-" + shipment.getId(),
                "Shipment created", "Shipment " + shipment.getShipmentNumber()
                        + " has been created.");
        return toResponse(shipment);
    }

    @Transactional
    public ShipmentResponse assign(Authentication authentication, Long id,
                                   AssignShipmentRequest request) {
        User user = currentUser(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCompanyForUpdate(
                        id, user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        // Reassignment stays possible until the shipment is finished: a
        // driver who has accepted or even picked the parcel up can still be
        // replaced (breakdown, wrong vehicle, ...). Only the terminal
        // statuses are closed to assignment.
        if (shipment.getStatus() == ShipmentStatus.DELIVERED
                || shipment.getStatus() == ShipmentStatus.CANCELLED) {
            throw new IllegalArgumentException(
                    "Delivered or cancelled shipments cannot be assigned");
        }
        Driver driver = driverRepository.findByIdAndCompanyForUpdate(
                        request.driverId(), user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        if (!driver.isActive()) {
            throw new IllegalArgumentException("Cannot assign a deactivated driver");
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (driver.getLicenseExpiryDate().isBefore(today)) {
            throw new IllegalArgumentException("Cannot assign a driver with an expired license");
        }
        Vehicle vehicle = vehicleRepository.findByIdAndCompanyForUpdate(
                        request.vehicleId(), user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));
        if (!vehicle.isActive()) {
            throw new IllegalArgumentException("Cannot assign a deactivated vehicle");
        }
        if (vehicle.getInsuranceExpiryDate().isBefore(today)) {
            throw new IllegalArgumentException("Cannot assign a vehicle with expired insurance");
        }
        if (shipmentRepository.existsByCompanyAndAssignedDriverAndStatusInAndIdNot(
                user.getCompany(), driver, ShipmentStatus.ACTIVE, shipment.getId())) {
            throw new DataConflictException("Driver already has an active shipment");
        }
        if (shipmentRepository.existsByCompanyAndAssignedVehicleAndStatusInAndIdNot(
                user.getCompany(), vehicle, ShipmentStatus.ACTIVE, shipment.getId())) {
            throw new DataConflictException("Vehicle already has an active shipment");
        }
        ShipmentStatus oldStatus = shipment.getStatus();
        Driver previousDriver = shipment.getAssignedDriver();
        Vehicle previousVehicle = shipment.getAssignedVehicle();
        if (sameId(previousDriver, driver) && sameId(previousVehicle, vehicle)) {
            // A no-change "reassignment" must not silently reset progress
            // (e.g. PICKED_UP back to ASSIGNED) with no history or alert.
            throw new DataConflictException(
                    "Shipment is already assigned to this driver and vehicle");
        }
        shipment.setAssignedDriver(driver);
        shipment.setAssignedVehicle(vehicle);
        // Always back to ASSIGNED, even when reassigning after pickup: the
        // new driver must accept and then mark PICKED_UP, which is their
        // confirmation that the parcel is physically with them now. Keeping
        // e.g. IN_TRANSIT would claim progress the new driver never made
        // and skip that possession check. The status history row below
        // (old status -> ASSIGNED) plus the assignment history keep the
        // earlier progress auditable.
        shipment.setStatus(ShipmentStatus.ASSIGNED);
        if (oldStatus == ShipmentStatus.OUT_FOR_DELIVERY) {
            // The receiver's delivery code was issued for the previous
            // driver's attempt; kill it so it cannot be used after the
            // handover. A fresh code is issued when the new driver next
            // reaches OUT_FOR_DELIVERY.
            deliveryOtpService.invalidateForStatusChange(
                    shipment, user, "INVALIDATED_REASSIGNMENT");
        }
        shipment = shipmentRepository.save(shipment);
        recordStatus(shipment, oldStatus, ShipmentStatus.ASSIGNED, request.remarks(), user);
        if (!sameId(previousDriver, driver) || !sameId(previousVehicle, vehicle)) {
            ShipmentAssignmentHistory assignment = new ShipmentAssignmentHistory();
            assignment.setShipment(shipment);
            assignment.setPreviousDriver(previousDriver);
            assignment.setNewDriver(driver);
            assignment.setPreviousVehicle(previousVehicle);
            assignment.setNewVehicle(vehicle);
            assignment.setActor(user);
            assignment.setChangedAt(Instant.now());
            assignmentHistoryRepository.save(assignment);
            boolean reassignment = previousDriver != null
                    && !sameId(previousDriver, driver);
            publishShipmentNotification(shipment,
                    "shipment-assigned-" + shipment.getId() + "-" + UUID.randomUUID(),
                    reassignment ? "Shipment reassigned" : "Shipment assigned",
                    reassignment
                            ? "Shipment " + shipment.getShipmentNumber()
                                    + " has been reassigned to a new driver."
                            : "Shipment " + shipment.getShipmentNumber()
                                    + " has been assigned for delivery.");
            notifyDriversOfAssignment(shipment, previousDriver, driver, oldStatus);
        }
        return toResponse(shipment);
    }

    @Transactional(noRollbackFor = InvalidDeliveryOtpException.class)
    public ShipmentResponse updateStatus(Authentication authentication, Long id,
                                         UpdateShipmentStatusRequest request) {
        User user = currentUser(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCompanyForUpdate(id, user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        verifyDriverAssignment(user, shipment);

        if (!ALLOWED_TRANSITIONS.get(shipment.getStatus()).contains(request.status())) {
            throw new IllegalArgumentException(
                    "Invalid shipment status transition from " + shipment.getStatus()
                            + " to " + request.status());
        }
        if (user.getRole() == Role.DRIVER
                && request.status() == ShipmentStatus.CANCELLED) {
            throw new AccessDeniedException("Drivers cannot cancel shipments");
        }
        if (request.status() == ShipmentStatus.DELIVERED) {
            requireDeliveryProof(shipment);
            requireCustomerSignature(shipment);
            deliveryOtpService.verifyForDelivery(shipment, request.deliveryOtp(), user);
        } else if (shipment.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY) {
            deliveryOtpService.invalidateForStatusChange(
                    shipment, user, "INVALIDATED_STATUS_CHANGE");
        }

        ShipmentStatus oldStatus = shipment.getStatus();
        shipment.setStatus(request.status());
        shipment = shipmentRepository.save(shipment);
        if (request.status() == ShipmentStatus.OUT_FOR_DELIVERY) {
            deliveryOtpService.createForOutForDelivery(shipment);
        }
        recordStatus(shipment, oldStatus, request.status(), request.remarks(), user);
        publishShipmentNotification(shipment,
                "shipment-status-" + shipment.getId() + "-" + UUID.randomUUID(),
                "Shipment status updated", "Shipment " + shipment.getShipmentNumber()
                        + " status is now "
                        + shipment.getStatus().name().replace('_', ' ').toLowerCase(Locale.ROOT)
                        + ".");
        if (request.status() == ShipmentStatus.CANCELLED
                && shipment.getAssignedDriver() != null) {
            notifyDriver(shipment.getAssignedDriver(), shipment, "Shipment cancelled",
                    "Shipment " + shipment.getShipmentNumber()
                            + " was cancelled. You no longer need to deliver it.");
        }
        return toResponse(shipment);
    }

    @Transactional
    public ShipmentResponse deliverByAdminException(Authentication authentication, Long id,
                                                     DeliveryExceptionRequest request) {
        User user = currentUser(authentication);
        if (user.getRole() != Role.COMPANY_ADMIN) {
            throw new AccessDeniedException("Only a company administrator can approve an exception");
        }
        Shipment shipment = shipmentRepository.findByIdAndCompanyForUpdate(id, user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (shipment.getStatus() != ShipmentStatus.OUT_FOR_DELIVERY) {
            throw new IllegalArgumentException(
                    "Delivery exceptions are only available for out-for-delivery shipments");
        }
        requireDeliveryProof(shipment);
        ShipmentDeliveryException exception = new ShipmentDeliveryException();
        exception.setShipment(shipment);
        exception.setActor(user);
        exception.setReason(request.reason().trim());
        exception.setCreatedAt(Instant.now());
        deliveryExceptionRepository.save(exception);
        deliveryOtpService.invalidateForStatusChange(
                shipment, user, "INVALIDATED_ADMIN_EXCEPTION");
        shipment.setStatus(ShipmentStatus.DELIVERED);
        shipment = shipmentRepository.save(shipment);
        String remarks = "Administrator delivery exception: " + request.reason().trim();
        if (request.remarks() != null && !request.remarks().isBlank()) {
            remarks += "; " + request.remarks().trim();
        }
        recordStatus(shipment, ShipmentStatus.OUT_FOR_DELIVERY,
                ShipmentStatus.DELIVERED, remarks, user);
        publishShipmentNotification(shipment,
                "shipment-status-" + shipment.getId() + "-" + UUID.randomUUID(),
                "Shipment delivered", "Shipment " + shipment.getShipmentNumber()
                        + " has been marked delivered.");
        return toResponse(shipment);
    }

    private void requireCustomerSignature(Shipment shipment) {
        if (!documentRepository.existsByShipmentAndDocumentType(
                shipment, DocumentType.SIGNATURE)) {
            throw new IllegalArgumentException("A customer signature document is required");
        }
    }

    private void requireDeliveryProof(Shipment shipment) {
        if (!documentRepository.existsByShipmentAndDocumentType(
                shipment, DocumentType.DELIVERY_PROOF)) {
            throw new IllegalArgumentException(
                    "At least one delivery proof document is required");
        }
    }

    @Transactional(readOnly = true)
    public ShipmentTrackingResponse track(String shipmentNumber, String token) {
        // Public endpoint: the sequential shipment number alone is not
        // enough; the unguessable tracking token must match too. Missing
        // or wrong tokens get the same 404 as an unknown number.
        Shipment shipment = (token == null || token.isBlank()
                ? java.util.Optional.<Shipment>empty()
                : shipmentRepository.findByShipmentNumberAndPublicTrackingToken(
                        shipmentNumber, token.trim()))
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        // Driver positions and street addresses are never included publicly.
        return ShipmentTrackingResponse.fromPublic(
                shipment, historyRepository.findAllByShipmentOrderByChangedAtAscIdAsc(shipment));
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private Shipment findForCompany(Long id, Company company) {
        return shipmentRepository.findByIdAndCompany(id, company)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
    }

    private void verifyDriverAssignment(User user, Shipment shipment) {
        if (user.getRole() == Role.DRIVER
                && (user.getDriver() == null || !user.getDriver().isActive()
                || shipment.getAssignedDriver() == null
                || !user.getDriver().getId().equals(shipment.getAssignedDriver().getId()))) {
            throw new AccessDeniedException("Shipment is not assigned to this driver");
        }
    }

    private ShipmentResponse toResponse(Shipment shipment) {
        return ShipmentResponse.from(shipment,
                historyRepository.findAllByShipmentOrderByChangedAtAscIdAsc(shipment));
    }

    private void recordStatus(Shipment shipment, ShipmentStatus oldStatus,
                              ShipmentStatus newStatus, String remarks, User actor) {
        ShipmentStatusHistory history = new ShipmentStatusHistory();
        history.setShipment(shipment);
        history.setOldStatus(oldStatus);
        history.setNewStatus(newStatus);
        history.setRemarks(trimToNull(remarks));
        history.setChangedBy(actor.getEmail());
        history.setActor(actor);
        history.setChangedAt(Instant.now());
        historyRepository.save(history);
    }

    private boolean sameId(Driver left, Driver right) {
        return left != null && right != null && left.getId().equals(right.getId());
    }

    private boolean sameId(Vehicle left, Vehicle right) {
        return left != null && right != null && left.getId().equals(right.getId());
    }

    private void publishShipmentNotification(Shipment shipment, String eventKey,
                                             String subject, String message) {
        eventPublisher.publishEvent(new NotificationRequestedEvent(
                eventKey, shipment.getCustomerEmail(), shipment.getCustomerPhone(),
                subject, message, "SHIPMENT", shipment.getId()));
        inAppNotificationService.notifyCompanyStaff(shipment.getCompany(),
                subject, message, "SHIPMENT", shipment.getId());
    }

    /* Drivers only hear about changes to their own work, not every status step. */
    private void notifyDriversOfAssignment(Shipment shipment, Driver previous, Driver current,
                                           ShipmentStatus previousStatus) {
        String number = shipment.getShipmentNumber();
        boolean alreadyPickedUp = previousStatus == ShipmentStatus.PICKED_UP
                || previousStatus == ShipmentStatus.IN_TRANSIT
                || previousStatus == ShipmentStatus.OUT_FOR_DELIVERY;
        if (sameId(previous, current)) {
            notifyDriver(current, shipment, "Vehicle changed",
                    "The vehicle for shipment " + number + " has changed."
                            + (alreadyPickedUp
                                    ? " Please accept the assignment again and confirm"
                                            + " the parcel is with you by marking it picked up."
                                    : ""));
            return;
        }
        notifyDriver(current, shipment, "New shipment assigned to you",
                alreadyPickedUp
                        ? "Shipment " + number + " was already picked up and has been"
                                + " reassigned to you. Collect the parcel, accept the"
                                + " assignment and mark it picked up to confirm it is"
                                + " with you, then deliver to "
                                + shipment.getDeliveryAddress() + "."
                        : "Shipment " + number + ": pick up from " + shipment.getPickupAddress()
                                + " and deliver to " + shipment.getDeliveryAddress() + ".");
        if (previous != null) {
            notifyDriver(previous, shipment, "Shipment reassigned",
                    "Shipment " + number + " is no longer assigned to you."
                            + (alreadyPickedUp
                                    ? " Please hand the parcel over as arranged by your"
                                            + " dispatcher."
                                    : ""));
        }
    }

    private void notifyDriver(Driver driver, Shipment shipment, String title, String message) {
        userRepository.findByDriver(driver).ifPresent(driverUser ->
                inAppNotificationService.notifyUser(
                        driverUser, title, message, "SHIPMENT", shipment.getId()));
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
