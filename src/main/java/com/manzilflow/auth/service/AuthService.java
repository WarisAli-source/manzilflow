package com.manzilflow.auth.service;


import com.manzilflow.auth.dto.request.LoginRequest;
import com.manzilflow.auth.dto.request.RegisterCompanyRequest;
import com.manzilflow.auth.dto.response.AuthResponse;
import com.manzilflow.auth.dto.response.LoginChallengeResponse;
import com.manzilflow.auth.dto.request.VerifyLoginOtpRequest;
import com.manzilflow.company.entity.Company;
import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.event.SensitiveEmailRequestedEvent;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final OtpChallengeService otpChallengeService;
    private final LoginSecurityService loginSecurityService;
    private final ApplicationEventPublisher eventPublisher;
    private final boolean emailEnabled;
    private final boolean localOtpInboxEnabled;

    public AuthService(CompanyRepository companyRepository,
                       UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       OtpChallengeService otpChallengeService,
                       LoginSecurityService loginSecurityService,
                       ApplicationEventPublisher eventPublisher,
                       @Value("${app.notifications.email-enabled:false}") boolean emailEnabled,
                       @Value("${app.otp.local-inbox.enabled:false}") boolean localOtpInboxEnabled) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.otpChallengeService = otpChallengeService;
        this.loginSecurityService = loginSecurityService;
        this.eventPublisher = eventPublisher;
        this.emailEnabled = emailEnabled;
        this.localOtpInboxEnabled = localOtpInboxEnabled;
    }

    @Transactional
    public AuthResponse registerCompany(RegisterCompanyRequest request) {
        String companyEmail = normalizeEmail(request.companyEmail());
        String userEmail = normalizeEmail(request.email());
        if (companyRepository.existsByEmailIgnoreCase(companyEmail)) {
            throw new IllegalArgumentException("Company email already registered");
        }
        if (userRepository.existsByEmailIgnoreCase(userEmail)) {
            throw new IllegalArgumentException("User email already registered");
        }

        Company company = new Company();
        company.setName(request.companyName());
        company.setEmail(companyEmail);
        company.setPhone(request.companyPhone());
        company.setGstNumber(request.gstNumber());
        company.setAddress(request.address());
        company = companyRepository.save(company);

        User user = new User();
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(userEmail);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.COMPANY_ADMIN);
        user.setCompany(company);
        user = userRepository.save(user);

        logger.info("event=auth.registration.succeeded requestId={} userId={} companyId={} role={}",
                MDC.get("requestId"), user.getId(), company.getId(), user.getRole());
        return toResponse(user);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public LoginChallengeResponse login(LoginRequest request, String remoteAddress) {
        String email = normalizeEmail(request.email());
        loginSecurityService.assertAllowed("company:" + email, remoteAddress);
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !canSignIn(user)
                || !passwordEncoder.matches(request.password(), user.getPassword())) {
            loginSecurityService.recordFailure("company:" + email, remoteAddress);
            logger.warn("event=auth.login.failed requestId={} reason=invalid_credentials",
                    MDC.get("requestId"));
            throw new BadCredentialsException("Invalid credentials");
        }
        loginSecurityService.recordSuccess("company:" + email, remoteAddress);
        if (!emailEnabled && !localOtpInboxEnabled) {
            throw new com.manzilflow.common.exception.OtpDeliveryUnavailableException(
                    "Configure email delivery or enable the local OTP inbox before signing in");
        }
        Instant now = Instant.now();
        if (otpChallengeService.recentIssueCountForUser(
                user, OtpPurpose.USER_LOGIN, now.minus(Duration.ofMinutes(15))) >= 5) {
            throw new com.manzilflow.common.exception.RateLimitExceededException(
                    "Login code request limit reached; try again later");
        }
        String code = newCode();
        var challenge = otpChallengeService.issue(OtpPurpose.USER_LOGIN, null, null, user,
                user.getEmail(), code, now.plus(Duration.ofMinutes(10)), 5, 0);
        eventPublisher.publishEvent(new SensitiveEmailRequestedEvent("user-login", user.getEmail(),
                "Your ManzilFlow sign-in code is " + code + ". It expires in 10 minutes."));
        logger.info("event=auth.login.challenge_issued requestId={} userId={} role={}",
                MDC.get("requestId"), user.getId(), user.getRole());
        return new LoginChallengeResponse(user.getEmail(), user.getRole().name(),
                challenge.getExpiresAt());
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse verifyLogin(VerifyLoginOtpRequest request) {
        User user = userRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
                .filter(this::canSignIn)
                .orElseThrow(() -> new BadCredentialsException("Invalid sign-in code"));
        if (!otpChallengeService.verifyForUser(user, OtpPurpose.USER_LOGIN, request.code())) {
            logger.warn("event=auth.login.otp_rejected requestId={} userId={}",
                    MDC.get("requestId"), user.getId());
            throw new BadCredentialsException("Invalid or expired sign-in code");
        }
        logger.info("event=auth.login.succeeded requestId={} userId={} companyId={} role={}",
                MDC.get("requestId"), user.getId(), user.getCompany().getId(), user.getRole());
        return toResponse(user);
    }

    private boolean canSignIn(User user) {
        return user.isEnabled() && !user.isPlatformManaged() && user.getCompany().isActive()
                && (user.getDriver() == null || user.getDriver().isActive());
    }

    private AuthResponse toResponse(User user) {
        return new AuthResponse(
                jwtService.generateToken(user.getEmail()),
                user.getCompany().getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getRole(),
                user.isMustChangePassword()
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String newCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }
}
