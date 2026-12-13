package com.manzilflow.dispatch.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.manzilflow.company.entity.Company;
import com.manzilflow.dispatch.dto.response.DispatchAvailabilityResponse;
import com.manzilflow.dispatch.dto.response.DispatchMapResponse;
import com.manzilflow.shipment.dto.response.DriverLocationResponse;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.DriverLocationRepository;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.repository.VehicleRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchService {

    private static final int EXPIRY_WARNING_DAYS = 30;
    private static final List<ShipmentStatus> ACTIVE_STATUSES = List.of(
            ShipmentStatus.ASSIGNED, ShipmentStatus.ACCEPTED, ShipmentStatus.PICKED_UP,
            ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY);

    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;
    private final ShipmentRepository shipmentRepository;
    private final DriverLocationRepository locationRepository;
    private final UserRepository userRepository;

    public DispatchService(DriverRepository driverRepository,
                           VehicleRepository vehicleRepository,
                           ShipmentRepository shipmentRepository,
                           DriverLocationRepository locationRepository,
                           UserRepository userRepository) {
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
        this.shipmentRepository = shipmentRepository;
        this.locationRepository = locationRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public DispatchAvailabilityResponse availability(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        Company company = user.getCompany();
        Set<Long> occupiedDriverIds = new HashSet<>(
                shipmentRepository.findAssignedDriverIds(company, ACTIVE_STATUSES));
        Set<Long> occupiedVehicleIds = new HashSet<>(
                shipmentRepository.findAssignedVehicleIds(company, ACTIVE_STATUSES));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate warningThreshold = today.plusDays(EXPIRY_WARNING_DAYS);

        List<DispatchAvailabilityResponse.DriverAvailability> drivers =
                driverRepository.findAllByCompanyAndActiveTrueOrderByFirstNameAscLastNameAsc(company)
                        .stream()
                        .map(driver -> new DispatchAvailabilityResponse.DriverAvailability(
                                driver.getId(),
                                driver.getFirstName() + " " + driver.getLastName(),
                                !occupiedDriverIds.contains(driver.getId())
                                        && !driver.getLicenseExpiryDate().isBefore(today),
                                driver.getLicenseExpiryDate(),
                                expiryAlert(driver.getLicenseExpiryDate(), today, warningThreshold)))
                        .toList();
        List<DispatchAvailabilityResponse.VehicleAvailability> vehicles =
                vehicleRepository.findAllByCompanyAndActiveTrueOrderByVehicleNumberAsc(company)
                        .stream()
                        .map(vehicle -> new DispatchAvailabilityResponse.VehicleAvailability(
                                vehicle.getId(),
                                vehicle.getVehicleNumber(),
                                !occupiedVehicleIds.contains(vehicle.getId())
                                        && !vehicle.getInsuranceExpiryDate().isBefore(today),
                                vehicle.getInsuranceExpiryDate(),
                                expiryAlert(vehicle.getInsuranceExpiryDate(), today,
                                        warningThreshold)))
                        .toList();
        return new DispatchAvailabilityResponse(drivers, vehicles);
    }

    @Transactional(readOnly = true)
    public DispatchMapResponse map(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        Company company = user.getCompany();
        List<ShipmentStatus> activeStatuses = ACTIVE_STATUSES;
        List<Shipment> shipments = shipmentRepository
                .findAllByCompanyAndStatusInOrderByCreatedAtDesc(company, activeStatuses);
        Map<Long, DriverLocationResponse> latestLocations = locationRepository
                .findLatestByCompanyAndShipmentStatusIn(company, activeStatuses).stream()
                .collect(java.util.stream.Collectors.toMap(
                        location -> location.getShipment().getId(),
                        DriverLocationResponse::from));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        List<DispatchMapResponse.ShipmentMapItem> items = shipments.stream()
                .map(shipment -> new DispatchMapResponse.ShipmentMapItem(
                        shipment.getId(),
                        shipment.getShipmentNumber(),
                        shipment.getStatus(),
                        shipment.getPickupAddress(),
                        shipment.getDeliveryAddress(),
                        shipment.getAssignedDriver() == null
                                ? null : shipment.getAssignedDriver().getId(),
                        shipment.getAssignedDriver() == null ? null
                                : shipment.getAssignedDriver().getFirstName() + " "
                                + shipment.getAssignedDriver().getLastName(),
                        shipment.getAssignedVehicle() == null ? null
                                : shipment.getAssignedVehicle().getVehicleNumber(),
                        shipment.getEstimatedDeliveryDate(),
                        shipment.getEstimatedDeliveryDate() != null
                                && shipment.getEstimatedDeliveryDate().isBefore(today),
                        latestLocations.get(shipment.getId())))
                .toList();
        return new DispatchMapResponse(Instant.now(), items);
    }

    private String expiryAlert(LocalDate expiryDate, LocalDate today,
                               LocalDate warningThreshold) {
        if (expiryDate.isBefore(today)) {
            return "EXPIRED";
        }
        return expiryDate.isBefore(warningThreshold) || expiryDate.isEqual(warningThreshold)
                ? "EXPIRING_SOON" : "NONE";
    }
}
