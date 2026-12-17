package com.manzilflow.driver.service;


import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.util.PhoneNumbers;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.driver.dto.request.DriverRequest;
import com.manzilflow.driver.dto.response.DriverResponse;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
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
public class DriverService {

    private final DriverRepository driverRepository;
    private final UserRepository userRepository;
    private final ShipmentRepository shipmentRepository;

    public DriverService(DriverRepository driverRepository,
                         UserRepository userRepository,
                         ShipmentRepository shipmentRepository) {
        this.driverRepository = driverRepository;
        this.userRepository = userRepository;
        this.shipmentRepository = shipmentRepository;
    }

    @Transactional(readOnly = true)
    public List<DriverResponse> list(Authentication authentication) {
        return driverRepository.findAllByCompany(currentCompany(authentication)).stream()
                .map(DriverResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DriverResponse get(Authentication authentication, Long id) {
        return DriverResponse.from(findForCurrentCompany(authentication, id));
    }

    @Transactional
    public DriverResponse create(Authentication authentication, DriverRequest request) {
        Company company = currentCompany(authentication);
        ensureDriverCodeAvailable(company, request.driverCode(), null);

        ensurePhoneAvailable(request.phoneNumber(), null);
        if (company.getMaxDrivers() != null
                && driverRepository.countByCompanyAndActiveTrue(company) >= company.getMaxDrivers()) {
            throw new DataConflictException("Your plan allows " + company.getMaxDrivers()
                    + " active drivers. Ask ManzilFlow to upgrade your plan.");
        }

        Driver driver = new Driver();
        driver.setCompany(company);
        applyRequest(driver, request);
        driver.setActive(true);
        return DriverResponse.from(driverRepository.save(driver));
    }

    @Transactional
    public DriverResponse update(Authentication authentication, Long id,
                                 DriverRequest request) {
        Driver driver = findForCurrentCompany(authentication, id);
        ensureDriverCodeAvailable(driver.getCompany(), request.driverCode(), driver.getId());
        if (!PhoneNumbers.digits(driver.getPhoneNumber())
                .equals(PhoneNumbers.digits(request.phoneNumber()))) {
            ensurePhoneAvailable(request.phoneNumber(), driver.getId());
        }
        applyRequest(driver, request);
        return DriverResponse.from(driverRepository.save(driver));
    }

    @Transactional
    public void deactivate(Authentication authentication, Long id) {
        Driver driver = findForCurrentCompany(authentication, id);
        if (shipmentRepository.existsByCompanyAndAssignedDriverAndStatusInAndIdNot(
                driver.getCompany(), driver, ShipmentStatus.ACTIVE, -1L)) {
            throw new DataConflictException(
                    "This driver has a shipment in progress; reassign or finish it first");
        }
        driver.setActive(false);
        driverRepository.save(driver);
    }

    // Phone numbers are unique across all companies, not just this one:
    // driver OTP sign-in resolves a number globally and refuses ambiguous
    // numbers, so a second company reusing one would lock both drivers out.
    // Follow-up: persist a normalised phone column and add a unique index
    // once existing duplicates are cleaned up.
    private void ensurePhoneAvailable(String phoneNumber, Long excludedId) {
        String digits = PhoneNumbers.digits(phoneNumber);
        if (digits.length() < 10) {
            throw new IllegalArgumentException("Enter a valid driver phone number");
        }
        boolean taken = driverRepository.findAllByPhoneSuffix(digits.substring(digits.length() - 4))
                .stream()
                .anyMatch(other -> !other.getId().equals(excludedId)
                        && PhoneNumbers.digits(other.getPhoneNumber()).equals(digits));
        if (taken) {
            throw new IllegalArgumentException(
                    "Another driver already uses this phone number");
        }
    }

    private void applyRequest(Driver driver, DriverRequest request) {
        driver.setDriverCode(request.driverCode().trim());
        driver.setFirstName(request.firstName().trim());
        driver.setLastName(request.lastName().trim());
        driver.setPhoneNumber(request.phoneNumber().trim());
        driver.setLicenseNumber(request.licenseNumber().trim());
        driver.setLicenseExpiryDate(request.licenseExpiryDate());
    }

    private void ensureDriverCodeAvailable(Company company, String driverCode, Long excludedId) {
        if (driverRepository.existsByCompanyAndDriverCodeIgnoreCase(company, driverCode.trim())) {
            if (excludedId == null || driverRepository.findByIdAndCompany(excludedId, company)
                    .map(driver -> !driver.getDriverCode().equalsIgnoreCase(driverCode.trim()))
                    .orElse(true)) {
                throw new IllegalArgumentException("Driver code already exists for this company");
            }
        }
    }

    private Company currentCompany(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return user.getCompany();
    }

    private Driver findForCurrentCompany(Authentication authentication, Long id) {
        return driverRepository.findByIdAndCompany(id, currentCompany(authentication))
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
    }
}
