package com.manzilflow.auth.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.manzilflow.auth.dto.response.AuthResponse;
import com.manzilflow.common.exception.OtpDeliveryUnavailableException;
import com.manzilflow.common.util.PhoneNumbers;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phone and one-time-code sign-in for drivers, who often have no email address.
 * The number must be on an active driver profile; the login account is created on first use.
 */
@Service
public class DriverAuthService {

    private static final Logger log = LoggerFactory.getLogger(DriverAuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DriverRepository driverRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final OtpChallengeService otpChallengeService;
    private final LoginSecurityService loginSecurityService;
    private final InAppNotificationService inAppNotificationService;
    private final ApplicationEventPublisher eventPublisher;
    private final boolean smsEnabled;
    private final boolean localOtpInboxEnabled;

    public DriverAuthService(DriverRepository driverRepository,
                             UserRepository userRepository,
                             PasswordEncoder passwordEncoder,
                             JwtService jwtService,
                             OtpChallengeService otpChallengeService,
                             LoginSecurityService loginSecurityService,
                             InAppNotificationService inAppNotificationService,
                             ApplicationEventPublisher eventPublisher,
                             @Value("${app.notifications.sms-enabled:false}") boolean smsEnabled,
                             @Value("${app.otp.local-inbox.enabled:false}")
                             boolean localOtpInboxEnabled) {
        this.driverRepository = driverRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.otpChallengeService = otpChallengeService;
        this.loginSecurityService = loginSecurityService;
        this.inAppNotificationService = inAppNotificationService;
        this.eventPublisher = eventPublisher;
        this.smsEnabled = smsEnabled;
        this.localOtpInboxEnabled = localOtpInboxEnabled;
    }

    /** Answers the same way for every number so driver numbers cannot be discovered. */
    @Transactional
    public void requestCode(String phoneNumber, String remoteAddress) {
        String digits = PhoneNumbers.digits(phoneNumber);
        loginSecurityService.assertAllowed(key(digits), remoteAddress);
        if (!smsEnabled && !localOtpInboxEnabled) {
            throw new OtpDeliveryUnavailableException(
                    "Configure SMS delivery before signing in");
        }
        if (findDriver(digits).isEmpty()) {
            return;
        }
        String recipient = "+" + digits;
        Instant now = Instant.now();
        if (otpChallengeService.recentIssueCountForRecipient(recipient,
                OtpPurpose.DRIVER_LOGIN, now.minus(Duration.ofMinutes(15))) >= 5) {
            log.warn("event=driver.login.rejected reason=code_limit");
            return;
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        otpChallengeService.issue(OtpPurpose.DRIVER_LOGIN, null, null, null,
                recipient, code, now.plus(Duration.ofMinutes(10)), 5, 0);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent("driver-login", recipient,
                "Your ManzilFlow driver sign-in code is " + code + ". It expires in 10 minutes."));
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse verify(String phoneNumber, String code, String remoteAddress) {
        String digits = PhoneNumbers.digits(phoneNumber);
        loginSecurityService.assertAllowed(key(digits), remoteAddress);
        Driver driver = findDriver(digits).orElse(null);
        if (driver == null || !otpChallengeService.verifyForRecipient(
                "+" + digits, OtpPurpose.DRIVER_LOGIN, code)) {
            loginSecurityService.recordFailure(key(digits), remoteAddress);
            throw new BadCredentialsException("Invalid or expired sign-in code");
        }
        User user = userRepository.findByDriver(driver).orElseGet(() -> createAccount(driver));
        if (!user.isEnabled() || user.getRole() != Role.DRIVER) {
            throw new BadCredentialsException("Sign-in is disabled for this driver");
        }
        loginSecurityService.recordSuccess(key(digits), remoteAddress);
        log.info("event=driver.login.succeeded userId={} companyId={}",
                user.getId(), user.getCompany().getId());
        return new AuthResponse(jwtService.generateToken(user.getEmail()),
                user.getCompany().getId(), user.getEmail(), user.getFirstName(),
                user.getLastName(), user.getRole(), user.isMustChangePassword());
    }

    /* A number shared by two active drivers is ambiguous, so it cannot sign in. */
    private Optional<Driver> findDriver(String digits) {
        if (digits.length() < 10) {
            return Optional.empty();
        }
        List<Driver> matches = driverRepository
                .findAllByPhoneSuffix(digits.substring(digits.length() - 4)).stream()
                .filter(driver -> driver.isActive() && driver.getCompany().isActive())
                .filter(driver -> PhoneNumbers.digits(driver.getPhoneNumber()).equals(digits))
                .toList();
        if (matches.size() != 1) {
            log.warn("event=driver.login.rejected reason={}",
                    matches.isEmpty() ? "unknown_number" : "shared_number");
            return Optional.empty();
        }
        return Optional.of(matches.getFirst());
    }

    private User createAccount(Driver driver) {
        User user = new User();
        user.setFirstName(driver.getFirstName());
        user.setLastName(driver.getLastName());
        // Accounts need a unique email; .invalid can never receive mail.
        user.setEmail("driver-" + driver.getId() + "-" + UUID.randomUUID() + "@drivers.invalid");
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setRole(Role.DRIVER);
        user.setCompany(driver.getCompany());
        user.setDriver(driver);
        user.setEnabled(true);
        user = userRepository.save(user);
        inAppNotificationService.notifyUser(user, "Welcome to the team",
                "You have been added to " + driver.getCompany().getName() + " as a driver.",
                null, null);
        return user;
    }

    private String key(String digits) {
        return "driver:" + digits;
    }
}
