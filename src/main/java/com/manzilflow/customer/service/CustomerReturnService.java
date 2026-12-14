package com.manzilflow.customer.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.dto.request.AssignCustomerReturnRequest;
import com.manzilflow.customer.dto.request.CreateCustomerReturnRequest;
import com.manzilflow.customer.dto.request.CustomerReturnLocationRequest;
import com.manzilflow.customer.dto.request.UpdateCustomerReturnRequest;
import com.manzilflow.customer.dto.request.UpdateCustomerReturnStatusRequest;
import com.manzilflow.customer.dto.response.CustomerReturnLocationResponse;
import com.manzilflow.customer.dto.response.CustomerReturnResponse;
import com.manzilflow.customer.dto.response.CustomerReturnStatusHistoryResponse;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerReturn;
import com.manzilflow.customer.entity.CustomerReturnLocation;
import com.manzilflow.customer.entity.CustomerReturnStatus;
import com.manzilflow.customer.entity.CustomerReturnStatusHistory;
import com.manzilflow.customer.repository.CustomerReturnLocationRepository;
import com.manzilflow.customer.repository.CustomerReturnRepository;
import com.manzilflow.customer.repository.CustomerReturnStatusHistoryRepository;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.notification.service.InAppNotificationService;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerReturnService {
    private static final List<CustomerReturnStatus> ACTIVE_RETURN_STATUSES = List.of(
            CustomerReturnStatus.ASSIGNED_FOR_PICKUP,
            CustomerReturnStatus.PICKED_UP,
            CustomerReturnStatus.IN_TRANSIT,
            CustomerReturnStatus.ARRIVED_AT_DISPATCHER);
    private static final List<ShipmentStatus> ACTIVE_SHIPMENT_STATUSES = List.of(
            ShipmentStatus.ASSIGNED, ShipmentStatus.ACCEPTED, ShipmentStatus.PICKED_UP,
            ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY);

    private final CustomerReturnRepository returnRepository;
    private final CustomerReturnStatusHistoryRepository historyRepository;
    private final CustomerReturnLocationRepository locationRepository;
    private final ShipmentRepository shipmentRepository;
    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;
    private final CustomerAccountService customerAccountService;
    private final UserRepository userRepository;
    private final InAppNotificationService notificationService;

    public CustomerReturnService(CustomerReturnRepository returnRepository,
                                 CustomerReturnStatusHistoryRepository historyRepository,
                                 CustomerReturnLocationRepository locationRepository,
                                 ShipmentRepository shipmentRepository,
                                 DriverRepository driverRepository,
                                 VehicleRepository vehicleRepository,
                                 CustomerAccountService customerAccountService,
                                 UserRepository userRepository,
                                 InAppNotificationService notificationService) {
        this.returnRepository = returnRepository;
        this.historyRepository = historyRepository;
        this.locationRepository = locationRepository;
        this.shipmentRepository = shipmentRepository;
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
        this.customerAccountService = customerAccountService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    @Transactional
    public CustomerReturnResponse request(Authentication authentication, Long shipmentId,
                                          CreateCustomerReturnRequest request) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCustomerForUpdate(
                        shipmentId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (shipment.getStatus() != ShipmentStatus.DELIVERED) {
            throw new IllegalArgumentException(
                    "A return can only be requested for a delivered shipment");
        }
        if (returnRepository.existsByShipment_Id(shipmentId)) {
            throw new IllegalArgumentException(
                    "A return request already exists for this shipment");
        }
        CustomerReturn customerReturn = new CustomerReturn();
        customerReturn.setShipment(shipment);
        customerReturn.setCustomer(customer);
        customerReturn.setReason(request.reason());
        customerReturn.setDescription(request.description().trim());
        customerReturn.setStatus(CustomerReturnStatus.REQUESTED);
        customerReturn = returnRepository.save(customerReturn);
        recordStatus(customerReturn, null, CustomerReturnStatus.REQUESTED,
                "Return requested by customer.", null, customer);
        notificationService.notifyCompanyStaff(shipment.getCompany(),
                "Customer return requested",
                "A customer requested a return for shipment "
                        + shipment.getShipmentNumber() + " (" + request.reason() + ").",
                "CUSTOMER_RETURN", customerReturn.getId());
        return response(customerReturn);
    }

    @Transactional(readOnly = true)
    public List<CustomerReturnResponse> customerReturns(Authentication authentication) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        return returnRepository.findAllByCustomerOrderByCreatedAtDesc(customer).stream()
                .map(this::response)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerReturnResponse customerReturn(Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        CustomerReturn customerReturn = returnRepository.findByIdAndCustomer(id, customer)
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        return response(customerReturn);
    }

    @Transactional(readOnly = true)
    public List<CustomerReturnResponse> companyReturns(Authentication authentication,
                                                         CustomerReturnStatus status) {
        User actor = companyUser(authentication);
        List<CustomerReturn> returns = status == null
                ? returnRepository.findAllByShipment_CompanyOrderByCreatedAtDesc(
                        actor.getCompany())
                : returnRepository.findAllByShipment_CompanyAndStatusOrderByCreatedAtDesc(
                        actor.getCompany(), status);
        return returns.stream().map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerReturnResponse> driverReturns(Authentication authentication) {
        User actor = driverUser(authentication);
        return returnRepository.findAllByAssignedDriverAndStatusInOrderByUpdatedAtDesc(
                        actor.getDriver(), ACTIVE_RETURN_STATUSES).stream()
                .map(this::response)
                .toList();
    }

    @Transactional
    public CustomerReturnResponse update(Authentication authentication, Long id,
                                         UpdateCustomerReturnRequest request) {
        User actor = companyUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_CompanyForUpdate(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        CustomerReturnStatus current = customerReturn.getStatus();
        CustomerReturnStatus next = request.status();
        boolean validTransition = (current == CustomerReturnStatus.REQUESTED
                && (next == CustomerReturnStatus.APPROVED
                || next == CustomerReturnStatus.REJECTED))
                || (current == CustomerReturnStatus.ARRIVED_AT_DISPATCHER
                && next == CustomerReturnStatus.RECEIVED);
        if (!validTransition) {
            throw new IllegalArgumentException(
                    "Invalid return status transition from " + current + " to " + next);
        }
        if (request.companyNote() != null && request.companyNote().isBlank()) {
            throw new IllegalArgumentException("Company note must not be blank");
        }
        customerReturn.setStatus(next);
        if (request.companyNote() != null) {
            customerReturn.setCompanyNote(request.companyNote().trim());
        }
        if (next == CustomerReturnStatus.APPROVED
                || next == CustomerReturnStatus.REJECTED) {
            customerReturn.setReviewedBy(actor);
        }
        if (next == CustomerReturnStatus.RECEIVED) {
            customerReturn.setReceivedBy(actor);
            customerReturn.setReceivedAt(Instant.now());
        }
        customerReturn = returnRepository.save(customerReturn);
        recordStatus(customerReturn, current, next,
                trimToNull(request.companyNote()), actor, null);
        notifyCustomerStatus(customerReturn, next);
        return response(customerReturn);
    }

    @Transactional
    public CustomerReturnResponse assign(Authentication authentication, Long id,
                                         AssignCustomerReturnRequest request) {
        User actor = companyUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_CompanyForUpdate(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        CustomerReturnStatus current = customerReturn.getStatus();
        if (current != CustomerReturnStatus.APPROVED
                && current != CustomerReturnStatus.ASSIGNED_FOR_PICKUP) {
            throw new IllegalArgumentException(
                    "Only approved returns can be assigned for pickup");
        }
        Driver driver = driverRepository.findByIdAndCompanyForUpdate(
                        request.driverId(), actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        if (!driver.isActive()) {
            throw new IllegalArgumentException("Cannot assign an inactive driver");
        }
        if (driver.getLicenseExpiryDate().isBefore(LocalDate.now(ZoneOffset.UTC))) {
            throw new IllegalArgumentException("Cannot assign a driver with an expired license");
        }
        User driverUser = userRepository.findByDriver(driver)
                .filter(User::isEnabled)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Driver must have an enabled user account to track this return"));
        Vehicle vehicle = vehicleRepository.findByIdAndCompanyForUpdate(
                        request.vehicleId(), actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));
        if (!vehicle.isActive()) {
            throw new IllegalArgumentException("Cannot assign an inactive vehicle");
        }
        if (vehicle.getInsuranceExpiryDate().isBefore(LocalDate.now(ZoneOffset.UTC))) {
            throw new IllegalArgumentException(
                    "Cannot assign a vehicle with expired insurance");
        }
        if (shipmentRepository.existsByCompanyAndAssignedDriverAndStatusInAndIdNot(
                actor.getCompany(), driver, ACTIVE_SHIPMENT_STATUSES,
                customerReturn.getShipment().getId())) {
            throw new IllegalArgumentException(
                    "Driver already has an active shipment assignment");
        }
        if (shipmentRepository.existsByCompanyAndAssignedVehicleAndStatusInAndIdNot(
                actor.getCompany(), vehicle, ACTIVE_SHIPMENT_STATUSES,
                customerReturn.getShipment().getId())) {
            throw new IllegalArgumentException(
                    "Vehicle already has an active shipment assignment");
        }
        if (returnRepository.existsByShipment_CompanyAndAssignedDriverAndStatusInAndIdNot(
                actor.getCompany(), driver, ACTIVE_RETURN_STATUSES, customerReturn.getId())) {
            throw new IllegalArgumentException(
                    "Driver already has an active return pickup");
        }
        if (returnRepository.existsByShipment_CompanyAndAssignedVehicleAndStatusInAndIdNot(
                actor.getCompany(), vehicle, ACTIVE_RETURN_STATUSES, customerReturn.getId())) {
            throw new IllegalArgumentException(
                    "Vehicle already has an active return pickup");
        }

        customerReturn.setAssignedDriver(driver);
        customerReturn.setAssignedVehicle(vehicle);
        customerReturn.setReturnDestinationAddress(request.returnDestinationAddress().trim());
        customerReturn.setStatus(CustomerReturnStatus.ASSIGNED_FOR_PICKUP);
        customerReturn = returnRepository.save(customerReturn);
        recordStatus(customerReturn, current, CustomerReturnStatus.ASSIGNED_FOR_PICKUP,
                "Pickup assigned. Return destination: "
                        + customerReturn.getReturnDestinationAddress(), actor, null);
        notificationService.notifyUser(driverUser, "Return pickup assigned",
                "You are assigned to pick up the return for shipment "
                        + customerReturn.getShipment().getShipmentNumber() + ".",
                "CUSTOMER_RETURN", customerReturn.getId());
        notificationService.notifyCustomer(customerReturn.getCustomer(),
                "Return pickup scheduled",
                "A driver has been assigned to pick up your return. Destination: "
                        + customerReturn.getReturnDestinationAddress() + ".",
                "CUSTOMER_RETURN", customerReturn.getId());
        return response(customerReturn);
    }

    @Transactional
    public CustomerReturnResponse updateDriverStatus(Authentication authentication, Long id,
                                                     UpdateCustomerReturnStatusRequest request) {
        User actor = driverUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_CompanyForUpdate(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        verifyAssignedDriver(actor, customerReturn);
        return advanceDriverStep(actor, customerReturn, request);
    }

    /** Lets the platform owner record the driver's steps without the driver's phone. */
    @Transactional
    public CustomerReturnResponse updateDriverStatusOnBehalf(
            Authentication authentication, Long id, UpdateCustomerReturnStatusRequest request) {
        User actor = companyUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_CompanyForUpdate(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        return advanceDriverStep(actor, customerReturn, request);
    }

    private CustomerReturnResponse advanceDriverStep(
            User actor, CustomerReturn customerReturn,
            UpdateCustomerReturnStatusRequest request) {
        CustomerReturnStatus current = customerReturn.getStatus();
        CustomerReturnStatus next = request.status();
        boolean validTransition = (current == CustomerReturnStatus.ASSIGNED_FOR_PICKUP
                && next == CustomerReturnStatus.PICKED_UP)
                || (current == CustomerReturnStatus.PICKED_UP
                && next == CustomerReturnStatus.IN_TRANSIT)
                || (current == CustomerReturnStatus.IN_TRANSIT
                && next == CustomerReturnStatus.ARRIVED_AT_DISPATCHER);
        if (!validTransition) {
            throw new IllegalArgumentException(
                    "Invalid return status transition from " + current + " to " + next);
        }
        customerReturn.setStatus(next);
        customerReturn = returnRepository.save(customerReturn);
        recordStatus(customerReturn, current, next, trimToNull(request.remarks()), actor, null);
        notifyCustomerStatus(customerReturn, next);
        notificationService.notifyCompanyStaff(customerReturn.getShipment().getCompany(),
                "Return status updated",
                "Return for shipment " + customerReturn.getShipment().getShipmentNumber()
                        + " is now " + next.name().toLowerCase() + ".",
                "CUSTOMER_RETURN", customerReturn.getId());
        return response(customerReturn);
    }

    @Transactional
    public CustomerReturnLocationResponse updateDriverLocation(
            Authentication authentication, Long id, CustomerReturnLocationRequest request) {
        User actor = driverUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_CompanyForUpdate(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        verifyAssignedDriver(actor, customerReturn);
        if (!ACTIVE_RETURN_STATUSES.contains(customerReturn.getStatus())
                || customerReturn.getStatus() == CustomerReturnStatus.ARRIVED_AT_DISPATCHER) {
            throw new IllegalArgumentException(
                    "Location updates are only accepted while the return is in transit");
        }
        if (request.estimatedArrivalAt() != null
                && request.estimatedArrivalAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Estimated arrival must be in the future");
        }
        CustomerReturnLocation location = new CustomerReturnLocation();
        location.setCustomerReturn(customerReturn);
        location.setDriver(actor.getDriver());
        location.setLatitude(request.latitude());
        location.setLongitude(request.longitude());
        location.setAccuracyMeters(request.accuracyMeters());
        location.setEstimatedArrivalAt(request.estimatedArrivalAt());
        location.setRecordedAt(Instant.now());
        return CustomerReturnLocationResponse.from(locationRepository.save(location));
    }

    @Transactional(readOnly = true)
    public List<CustomerReturnLocationResponse> customerLocationHistory(
            Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        CustomerReturn customerReturn = returnRepository.findByIdAndCustomer(id, customer)
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        return locationHistory(customerReturn);
    }

    @Transactional(readOnly = true)
    public List<CustomerReturnLocationResponse> companyLocationHistory(
            Authentication authentication, Long id) {
        User actor = companyUser(authentication);
        CustomerReturn customerReturn = returnRepository
                .findByIdAndShipment_Company(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        return locationHistory(customerReturn);
    }

    private List<CustomerReturnLocationResponse> locationHistory(CustomerReturn customerReturn) {
        return locationRepository
                .findTop100ByCustomerReturnOrderByRecordedAtDescIdDesc(customerReturn).stream()
                .map(CustomerReturnLocationResponse::from)
                .toList();
    }

    private CustomerReturnResponse response(CustomerReturn customerReturn) {
        CustomerReturnLocationResponse latestLocation = locationRepository
                .findFirstByCustomerReturnOrderByRecordedAtDescIdDesc(customerReturn)
                .map(CustomerReturnLocationResponse::from)
                .orElse(null);
        List<CustomerReturnStatusHistoryResponse> timeline = historyRepository
                .findAllByCustomerReturnOrderByChangedAtAscIdAsc(customerReturn).stream()
                .map(CustomerReturnStatusHistoryResponse::from)
                .toList();
        return CustomerReturnResponse.from(customerReturn, latestLocation, timeline);
    }

    private void notifyCustomerStatus(CustomerReturn customerReturn,
                                      CustomerReturnStatus status) {
        notificationService.notifyCustomer(customerReturn.getCustomer(),
                "Customer return " + status.name().toLowerCase(),
                "Your return for shipment "
                        + customerReturn.getShipment().getShipmentNumber()
                        + " is now " + status.name().toLowerCase()
                        + (customerReturn.getCompanyNote() == null ? "."
                        : ". Company note: " + customerReturn.getCompanyNote()),
                "CUSTOMER_RETURN", customerReturn.getId());
    }

    private void recordStatus(CustomerReturn customerReturn,
                              CustomerReturnStatus oldStatus,
                              CustomerReturnStatus newStatus,
                              String remarks,
                              User actorUser,
                              Customer actorCustomer) {
        CustomerReturnStatusHistory event = new CustomerReturnStatusHistory();
        event.setCustomerReturn(customerReturn);
        event.setOldStatus(oldStatus);
        event.setNewStatus(newStatus);
        event.setActorUser(actorUser);
        event.setActorCustomer(actorCustomer);
        event.setRemarks(remarks);
        event.setChangedAt(Instant.now());
        historyRepository.save(event);
    }

    private User companyUser(Authentication authentication) {
        User user = currentUser(authentication);
        if (user.getRole() != Role.COMPANY_ADMIN && user.getRole() != Role.DISPATCHER) {
            throw new AccessDeniedException(
                    "Only administrators and dispatchers can manage returns");
        }
        return user;
    }

    private User driverUser(Authentication authentication) {
        User user = currentUser(authentication);
        if (user.getRole() != Role.DRIVER || user.getDriver() == null
                || !user.getDriver().isActive()) {
            throw new AccessDeniedException("Only active drivers can manage assigned returns");
        }
        return user;
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private void verifyAssignedDriver(User user, CustomerReturn customerReturn) {
        if (customerReturn.getAssignedDriver() == null
                || !customerReturn.getAssignedDriver().getId()
                .equals(user.getDriver().getId())) {
            throw new AccessDeniedException("Return pickup is not assigned to this driver");
        }
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
