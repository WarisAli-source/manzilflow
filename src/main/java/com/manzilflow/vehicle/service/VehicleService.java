package com.manzilflow.vehicle.service;


import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.vehicle.dto.request.VehicleRequest;
import com.manzilflow.vehicle.dto.response.VehicleResponse;
import com.manzilflow.vehicle.entity.Vehicle;
import com.manzilflow.vehicle.repository.VehicleRepository;
import com.manzilflow.common.exception.ResourceNotFoundException;
import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VehicleService {

    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final ShipmentRepository shipmentRepository;

    public VehicleService(VehicleRepository vehicleRepository,
                          UserRepository userRepository,
                          ShipmentRepository shipmentRepository) {
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.shipmentRepository = shipmentRepository;
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(Authentication authentication) {
        return vehicleRepository.findAllByCompany(currentCompany(authentication)).stream()
                .map(VehicleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse get(Authentication authentication, Long id) {
        return VehicleResponse.from(findForCurrentCompany(authentication, id));
    }

    @Transactional
    public VehicleResponse create(Authentication authentication, VehicleRequest request) {
        Company company = currentCompany(authentication);
        ensureNumbersAvailable(company, request, null);

        Vehicle vehicle = new Vehicle();
        vehicle.setCompany(company);
        applyRequest(vehicle, request);
        vehicle.setActive(true);
        return VehicleResponse.from(vehicleRepository.save(vehicle));
    }

    @Transactional
    public VehicleResponse update(Authentication authentication, Long id,
                                  VehicleRequest request) {
        Vehicle vehicle = findForCurrentCompany(authentication, id);
        ensureNumbersAvailable(vehicle.getCompany(), request, vehicle);
        applyRequest(vehicle, request);
        return VehicleResponse.from(vehicleRepository.save(vehicle));
    }

    @Transactional
    public void deactivate(Authentication authentication, Long id) {
        Vehicle vehicle = findForCurrentCompany(authentication, id);
        if (shipmentRepository.existsByCompanyAndAssignedVehicleAndStatusInAndIdNot(
                vehicle.getCompany(), vehicle, ShipmentStatus.ACTIVE, -1L)) {
            throw new DataConflictException(
                    "This vehicle has a shipment in progress; reassign or finish it first");
        }
        vehicle.setActive(false);
        vehicleRepository.save(vehicle);
    }

    private void applyRequest(Vehicle vehicle, VehicleRequest request) {
        vehicle.setVehicleNumber(request.vehicleNumber().trim());
        vehicle.setVehicleType(request.vehicleType().trim());
        vehicle.setCapacity(request.capacity());
        vehicle.setRegistrationNumber(request.registrationNumber().trim());
        vehicle.setInsuranceExpiryDate(request.insuranceExpiryDate());
    }

    private void ensureNumbersAvailable(Company company, VehicleRequest request,
                                        Vehicle currentVehicle) {
        String vehicleNumber = request.vehicleNumber().trim();
        if ((currentVehicle == null
                || !currentVehicle.getVehicleNumber().equalsIgnoreCase(vehicleNumber))
                && vehicleRepository.existsByCompanyAndVehicleNumberIgnoreCase(company,
                vehicleNumber)) {
            throw new IllegalArgumentException("Vehicle number already exists for this company");
        }

        String registrationNumber = request.registrationNumber().trim();
        if ((currentVehicle == null
                || !currentVehicle.getRegistrationNumber().equalsIgnoreCase(registrationNumber))
                && vehicleRepository.existsByCompanyAndRegistrationNumberIgnoreCase(company,
                registrationNumber)) {
            throw new IllegalArgumentException(
                    "Registration number already exists for this company");
        }
    }

    private Company currentCompany(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return user.getCompany();
    }

    private Vehicle findForCurrentCompany(Authentication authentication, Long id) {
        return vehicleRepository.findByIdAndCompany(id, currentCompany(authentication))
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"));
    }
}
