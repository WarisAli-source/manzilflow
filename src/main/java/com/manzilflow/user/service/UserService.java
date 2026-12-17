package com.manzilflow.user.service;


import com.manzilflow.notification.service.CredentialMailer;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.user.dto.request.CreateUserRequest;
import com.manzilflow.user.dto.request.UpdateUserRequest;
import com.manzilflow.user.dto.response.UserResponse;
import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.entity.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DriverRepository driverRepository;
    private final InAppNotificationService inAppNotificationService;
    private final CredentialMailer credentialMailer;

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       DriverRepository driverRepository,
                       InAppNotificationService inAppNotificationService,
                       CredentialMailer credentialMailer) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.driverRepository = driverRepository;
        this.inAppNotificationService = inAppNotificationService;
        this.credentialMailer = credentialMailer;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> list(Authentication authentication) {
        Company company = currentCompany(authentication);
        return userRepository.findAllByCompany(company).stream()
                .filter(user -> !user.isPlatformManaged())
                .map(UserResponse::from)
                .toList();
    }

    @Transactional
    public UserResponse create(Authentication authentication,
                               CreateUserRequest request) {
        rejectCustomerRole(request.role());
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("User email already registered");
        }
        User user = new User();
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setCompany(currentCompany(authentication));
        Driver driver = resolveDriver(user.getCompany(), request.role(), request.driverId());
        if (driver != null && userRepository.existsByDriver(driver)) {
            throw new IllegalArgumentException("Driver already has a user account");
        }
        user.setDriver(driver);
        user.setEnabled(true);
        user.setMustChangePassword(true);
        user = userRepository.save(user);
        credentialMailer.welcome(user.getFirstName(), user.getCompany().getName(),
                user.getRole().name().replace('_', ' ').toLowerCase(Locale.ROOT),
                user.getEmail(), request.password());
        inAppNotificationService.notifyUser(user, "Welcome to the team",
                "You have been added to " + user.getCompany().getName() + " as "
                        + user.getRole().name().replace('_', ' ').toLowerCase(Locale.ROOT) + ".",
                null, null);
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse update(Authentication authentication,
                               Long id,
                               UpdateUserRequest request) {
        User actor = currentUser(authentication);
        User user = findForCurrentCompany(authentication, id);
        rejectCustomerRole(request.role());
        if (actor.getId().equals(user.getId())
                && (request.role() != Role.COMPANY_ADMIN
                    || !Boolean.TRUE.equals(request.enabled()))) {
            throw new DataConflictException(
                    "You cannot demote or disable your own account");
        }
        String email = normalizeEmail(request.email());
        if (!user.getEmail().equalsIgnoreCase(email)
                && userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("User email already registered");
        }
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(email);
        if (request.password() != null && !request.password().isBlank()) {
            user.setPassword(passwordEncoder.encode(request.password()));
            user.setMustChangePassword(true);
            credentialMailer.passwordReset(user.getFirstName(), email, request.password());
        }
        user.setRole(request.role());
        user.setEnabled(request.enabled());
        Driver driver = resolveDriver(user.getCompany(), request.role(), request.driverId());
        if (driver != null && userRepository.existsByDriverAndIdNot(driver, user.getId())) {
            throw new IllegalArgumentException("Driver already has a user account");
        }
        user.setDriver(driver);
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public void disable(Authentication authentication, Long id) {
        User actor = currentUser(authentication);
        User user = findForCurrentCompany(authentication, id);
        if (actor.getId().equals(user.getId())) {
            throw new DataConflictException(
                    "You cannot demote or disable your own account");
        }
        user.setEnabled(false);
        userRepository.save(user);
    }

    private void rejectCustomerRole(Role role) {
        if (role == Role.CUSTOMER) {
            throw new IllegalArgumentException(
                    "CUSTOMER accounts cannot be created or assigned here");
        }
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private Company currentCompany(Authentication authentication) {
        return currentUser(authentication).getCompany();
    }

    private User findForCurrentCompany(Authentication authentication, Long id) {
        return userRepository.findByIdAndCompany(id, currentCompany(authentication))
                .filter(user -> !user.isPlatformManaged())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Driver resolveDriver(Company company, Role role, Long driverId) {
        if (role != Role.DRIVER) {
            if (driverId != null) {
                throw new IllegalArgumentException("Only DRIVER users can be linked to a driver");
            }
            return null;
        }
        if (driverId == null) {
            throw new IllegalArgumentException("A driver profile is required for DRIVER users");
        }
        Driver driver = driverRepository.findByIdAndCompany(driverId, company)
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        if (!driver.isActive()) {
            throw new IllegalArgumentException("Cannot link a deactivated driver");
        }
        return driver;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
