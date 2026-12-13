package com.manzilflow.shipment.service;

import java.time.Instant;
import java.util.List;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.dto.request.DriverLocationRequest;
import com.manzilflow.shipment.dto.response.DriverLocationResponse;
import com.manzilflow.shipment.entity.DriverLocation;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.DriverLocationRepository;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TrackingService {

    private static final List<ShipmentStatus> ACTIVE_STATUSES = List.of(
            ShipmentStatus.ASSIGNED, ShipmentStatus.ACCEPTED, ShipmentStatus.PICKED_UP,
            ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY);

    private final DriverLocationRepository locationRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;

    public TrackingService(DriverLocationRepository locationRepository,
                           ShipmentRepository shipmentRepository,
                           UserRepository userRepository) {
        this.locationRepository = locationRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public DriverLocationResponse update(Authentication authentication,
                                         DriverLocationRequest request) {
        User user = currentUser(authentication);
        if (user.getRole() != Role.DRIVER || user.getDriver() == null
                || !user.getDriver().isActive()) {
            throw new AccessDeniedException("Only active drivers can submit location updates");
        }
        Shipment shipment = shipmentRepository.findByIdAndCompany(
                        request.shipmentId(), user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        Driver driver = user.getDriver();
        if (shipment.getAssignedDriver() == null
                || !driver.getId().equals(shipment.getAssignedDriver().getId())
                || !ACTIVE_STATUSES.contains(shipment.getStatus())) {
            throw new AccessDeniedException("Shipment is not actively assigned to this driver");
        }
        if (request.estimatedArrivalAt() != null
                && request.estimatedArrivalAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Estimated arrival must be in the future");
        }

        DriverLocation location = new DriverLocation();
        location.setCompany(user.getCompany());
        location.setDriver(driver);
        location.setShipment(shipment);
        location.setLatitude(request.latitude());
        location.setLongitude(request.longitude());
        location.setAccuracyMeters(request.accuracyMeters());
        location.setEstimatedArrivalAt(request.estimatedArrivalAt());
        location.setRecordedAt(Instant.now());
        return DriverLocationResponse.from(locationRepository.save(location));
    }

    @Transactional(readOnly = true)
    public List<DriverLocationResponse> history(Authentication authentication,
                                                String shipmentNumber) {
        User user = currentUser(authentication);
        Shipment shipment = shipmentRepository.findByShipmentNumber(shipmentNumber)
                .filter(found -> found.getCompany().getId().equals(user.getCompany().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (user.getRole() == Role.DRIVER
                && (user.getDriver() == null || !user.getDriver().isActive()
                || shipment.getAssignedDriver() == null
                || !user.getDriver().getId().equals(shipment.getAssignedDriver().getId()))) {
            throw new AccessDeniedException("Shipment is not assigned to this driver");
        }
        return locationRepository.findTop100ByShipmentOrderByRecordedAtDescIdDesc(shipment)
                .stream().map(DriverLocationResponse::from).toList();
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
