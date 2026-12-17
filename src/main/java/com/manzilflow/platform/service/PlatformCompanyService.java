package com.manzilflow.platform.service;

import java.util.List;
import java.util.UUID;

import com.manzilflow.auth.dto.request.RegisterCompanyRequest;
import com.manzilflow.auth.dto.response.AuthResponse;
import com.manzilflow.auth.service.AuthService;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.company.dto.request.UpdateCompanyRequest;
import com.manzilflow.company.entity.Company;
import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.driver.dto.response.DriverResponse;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.platform.dto.PlatformDtos;
import com.manzilflow.platform.dto.PlatformDtos.CompanyDetail;
import com.manzilflow.platform.dto.PlatformDtos.CompanySummary;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.user.dto.response.UserResponse;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.dto.response.VehicleResponse;
import com.manzilflow.vehicle.repository.VehicleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformCompanyService {

    private static final Logger log = LoggerFactory.getLogger(PlatformCompanyService.class);

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;
    private final AuthService authService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final com.manzilflow.shipment.repository.ShipmentRepository shipmentRepository;
    private final PlatformInsightsService insights;
    private final com.manzilflow.notification.service.CredentialMailer credentialMailer;

    public PlatformCompanyService(CompanyRepository companyRepository,
                                  UserRepository userRepository,
                                  DriverRepository driverRepository,
                                  VehicleRepository vehicleRepository,
                                  AuthService authService,
                                  JwtService jwtService,
                                  PasswordEncoder passwordEncoder,
                                  com.manzilflow.shipment.repository.ShipmentRepository shipmentRepository,
                                  PlatformInsightsService insights,
                                  com.manzilflow.notification.service.CredentialMailer credentialMailer) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
        this.authService = authService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.shipmentRepository = shipmentRepository;
        this.insights = insights;
        this.credentialMailer = credentialMailer;
    }

    @Transactional(readOnly = true)
    public List<CompanySummary> list() {
        return companyRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(Company::getName,
                        String.CASE_INSENSITIVE_ORDER))
                .map(CompanySummary::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public CompanyDetail detail(Long companyId) {
        Company company = find(companyId);
        return new CompanyDetail(CompanySummary.from(company),
                userRepository.findAllByCompany(company).stream()
                        .filter(user -> !user.isPlatformManaged())
                        .map(UserResponse::from).toList(),
                driverRepository.findAllByCompany(company).stream()
                        .map(DriverResponse::from).toList(),
                vehicleRepository.findAllByCompany(company).stream()
                        .map(VehicleResponse::from).toList());
    }

    @Transactional
    public CompanySummary setPlan(Long companyId, PlatformDtos.PlanRequest request) {
        Company company = find(companyId);
        company.setPlanName(request.planName().trim().toUpperCase(java.util.Locale.ROOT));
        company.setMaxDrivers(request.maxDrivers());
        company.setMaxShipmentsPerMonth(request.maxShipmentsPerMonth());
        company.setMonthlyPrice(request.monthlyPrice());
        insights.audit("PLAN_CHANGED", companyId, company.getPlanName() + ", drivers " + request.maxDrivers() + ", shipments " + request.maxShipmentsPerMonth());
        return CompanySummary.from(companyRepository.save(company));
    }

    @Transactional(readOnly = true)
    public PlatformDtos.PlatformOverview overview() {
        java.time.Instant now = java.time.Instant.now();
        java.time.Instant since = now.minus(java.time.Duration.ofDays(30));
        List<PlatformDtos.CompanyOverview> items = companyRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(Company::getName,
                        String.CASE_INSENSITIVE_ORDER))
                .map(company -> {
                    long recent = shipmentRepository
                            .countByCompanyAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                                    company, since, now.plusSeconds(60));
                    java.time.Instant last = shipmentRepository
                            .findFirstByCompanyOrderByCreatedAtDesc(company)
                            .map(com.manzilflow.shipment.entity.Shipment::getCreatedAt).orElse(null);
                    return new PlatformDtos.CompanyOverview(company.getId(), company.getName(),
                            company.isActive(), company.getPlanName(), company.getMonthlyPrice(),
                            company.getMaxDrivers(), company.getMaxShipmentsPerMonth(),
                            driverRepository.countByCompanyAndActiveTrue(company), recent,
                            shipmentRepository.countByCompany(company), last,
                            company.isActive() && recent == 0, company.getEmail(),
                            company.getPhone(), company.getCreatedAt(), company.getPlanPaidUntil(),
                            userRepository.findAllByCompany(company).stream()
                                    .filter(u -> !u.isPlatformManaged()).count(),
                            vehicleRepository.findAllByCompany(company).size());
                }).toList();
        return new PlatformDtos.PlatformOverview(items.size(),
                items.stream().filter(PlatformDtos.CompanyOverview::active).count(),
                items.stream().filter(PlatformDtos.CompanyOverview::dormant).count(),
                items.stream().mapToLong(PlatformDtos.CompanyOverview::shipmentsLast30Days).sum(),
                items.stream().filter(PlatformDtos.CompanyOverview::active)
                        .map(PlatformDtos.CompanyOverview::monthlyPrice)
                        .filter(java.util.Objects::nonNull)
                        .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add),
                items);
    }

    /** Same rules as self sign-up; the first admin's token is deliberately discarded. */
    @Transactional
    public CompanySummary create(RegisterCompanyRequest request) {
        AuthResponse admin = authService.registerCompany(request);
        userRepository.findByEmailIgnoreCase(request.email().trim()).ifPresent(first -> {
            first.setMustChangePassword(true);
            credentialMailer.welcome(first.getFirstName(), request.companyName(),
                    "company admin", first.getEmail(), request.password());
        });
        insights.audit("COMPANY_CREATED", admin.companyId(), request.companyName());
        return CompanySummary.from(find(admin.companyId()));
    }

    @Transactional
    public CompanySummary update(Long companyId, UpdateCompanyRequest request) {
        Company company = find(companyId);
        company.setName(request.companyName().trim());
        company.setEmail(request.email().trim().toLowerCase(java.util.Locale.ROOT));
        company.setPhone(request.phone().trim());
        company.setGstNumber(request.gstNumber());
        company.setAddress(request.address().trim());
        Company saved = companyRepository.saveAndFlush(company);
        insights.audit("COMPANY_UPDATED", companyId, saved.getName());
        return CompanySummary.from(saved);
    }

    @Transactional
    public void resetPassword(Long companyId, Long userId, String password) {
        User user = userRepository.findByIdAndCompany(userId, find(companyId))
                .filter(found -> !found.isPlatformManaged())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setPassword(passwordEncoder.encode(password));
        user.setMustChangePassword(true);
        credentialMailer.passwordReset(user.getFirstName(), user.getEmail(), password);
        insights.audit("PASSWORD_RESET", companyId, user.getEmail());
    }

    @Transactional
    public CompanySummary setCompanyActive(Long companyId, boolean active) {
        Company company = find(companyId);
        company.setActive(active);
        log.info("event=platform.company.status companyId={} active={}", companyId, active);
        insights.audit("COMPANY_" + (active ? "ACTIVATED" : "DEACTIVATED"), companyId, company.getName());
        return CompanySummary.from(companyRepository.save(company));
    }

    @Transactional
    public void setUserActive(Long companyId, Long userId, boolean active) {
        User user = userRepository.findByIdAndCompany(userId, find(companyId))
                .filter(found -> !found.isPlatformManaged())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setEnabled(active);
        insights.audit("USER_" + (active ? "ENABLED" : "DISABLED"), companyId, user.getEmail());
    }

    @Transactional
    public void setDriverActive(Long companyId, Long driverId, boolean active) {
        driverRepository.findByIdAndCompany(driverId, find(companyId))
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"))
                .setActive(active);
        insights.audit("DRIVER_" + (active ? "ACTIVATED" : "DEACTIVATED"), companyId, "driver " + driverId);
    }

    @Transactional
    public void setVehicleActive(Long companyId, Long vehicleId, boolean active) {
        vehicleRepository.findByIdAndCompany(vehicleId, find(companyId))
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found"))
                .setActive(active);
        insights.audit("VEHICLE_" + (active ? "ACTIVATED" : "DEACTIVATED"), companyId, "vehicle " + vehicleId);
    }

    /** Returns a company-admin session so every existing company screen and API works. */
    @Transactional
    public AuthResponse openSession(Long companyId, String platformPrincipal) {
        Company company = find(companyId);
        User operator = userRepository.findByCompanyAndPlatformManagedTrue(company)
                .orElseGet(() -> createOperator(company));
        String phone = platformPrincipal.substring(PlatformAccess.PRINCIPAL_PREFIX.length());
        log.info("event=platform.session.opened companyId={}", companyId);
        insights.audit("SESSION_OPENED", companyId, company.getName());
        return new AuthResponse(
                jwtService.generateToken(operator.getEmail(), PlatformAccess.OPERATOR_CLAIM, phone),
                company.getId(), operator.getEmail(), operator.getFirstName(),
                operator.getLastName(), operator.getRole(), false);
    }

    private User createOperator(Company company) {
        User operator = new User();
        operator.setFirstName("Platform");
        operator.setLastName("Admin");
        operator.setEmail("operator-" + UUID.randomUUID() + "@platform.invalid");
        // Never used: this account cannot sign in with a password.
        operator.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        operator.setRole(Role.COMPANY_ADMIN);
        operator.setCompany(company);
        operator.setPlatformManaged(true);
        return userRepository.save(operator);
    }

    private Company find(Long companyId) {
        return companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));
    }
}
