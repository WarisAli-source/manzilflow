package com.manzilflow.customer.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.dto.request.CustomerLoginRequest;
import com.manzilflow.customer.dto.request.CustomerPasswordResetRequest;
import com.manzilflow.customer.dto.request.CustomerPhoneCodeRequest;
import com.manzilflow.customer.dto.request.CustomerPhoneRequest;
import com.manzilflow.customer.dto.request.CustomerRegisterRequest;
import com.manzilflow.customer.dto.response.CustomerAuthResponse;
import com.manzilflow.customer.dto.response.CustomerLoginChallengeResponse;
import com.manzilflow.customer.dto.response.CustomerShipmentInvitationEventResponse;
import com.manzilflow.customer.dto.response.ShipmentInvitationIssueResponse;
import com.manzilflow.customer.dto.response.VerificationPendingResponse;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerPasswordReset;
import com.manzilflow.customer.entity.CustomerPhoneVerification;
import com.manzilflow.customer.entity.CustomerShipmentInvitation;
import com.manzilflow.customer.entity.CustomerShipmentInvitationEvent;
import com.manzilflow.customer.entity.CustomerShipmentInvitationEventType;
import com.manzilflow.customer.entity.OtpChallenge;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.customer.repository.CustomerPasswordResetRepository;
import com.manzilflow.customer.repository.CustomerPhoneVerificationRepository;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.customer.repository.CustomerShipmentInvitationRepository;
import com.manzilflow.customer.repository.CustomerShipmentInvitationEventRepository;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.MDC;

@Slf4j
@Service
public class CustomerAccountService {
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    private static final Duration INVITATION_TTL = Duration.ofDays(7);
    private static final Duration RESEND_WINDOW = Duration.ofHours(24);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CustomerRepository customerRepository;
    private final CustomerPhoneVerificationRepository verificationRepository;
    private final CustomerPasswordResetRepository passwordResetRepository;
    private final CustomerShipmentInvitationRepository invitationRepository;
    private final CustomerShipmentInvitationEventRepository invitationEventRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ApplicationEventPublisher eventPublisher;
    private final com.manzilflow.notification.service.CredentialMailer credentialMailer;
    private final OtpChallengeService otpChallengeService;
    private final CustomerDeliveryOtpService customerDeliveryOtpService;
    private final LoginSecurityService loginSecurityService;
    private final boolean smsEnabled;
    private final boolean localOtpInboxEnabled;

    public CustomerAccountService(CustomerRepository customerRepository,
                                  CustomerPhoneVerificationRepository verificationRepository,
                                  CustomerPasswordResetRepository passwordResetRepository,
                                  CustomerShipmentInvitationRepository invitationRepository,
                                  CustomerShipmentInvitationEventRepository invitationEventRepository,
                                  ShipmentRepository shipmentRepository,
                                  UserRepository userRepository,
                                  PasswordEncoder passwordEncoder,
                                  JwtService jwtService,
                                  ApplicationEventPublisher eventPublisher,
                                  com.manzilflow.notification.service.CredentialMailer credentialMailer,
                                  OtpChallengeService otpChallengeService,
                                  CustomerDeliveryOtpService customerDeliveryOtpService,
                                  LoginSecurityService loginSecurityService,
                                  @Value("${app.notifications.sms-enabled:false}") boolean smsEnabled,
                                  @Value("${app.otp.local-inbox.enabled:false}") boolean localOtpInboxEnabled) {
        this.customerRepository = customerRepository;
        this.verificationRepository = verificationRepository;
        this.passwordResetRepository = passwordResetRepository;
        this.invitationRepository = invitationRepository;
        this.invitationEventRepository = invitationEventRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.eventPublisher = eventPublisher;
        this.credentialMailer = credentialMailer;
        this.otpChallengeService = otpChallengeService;
        this.customerDeliveryOtpService = customerDeliveryOtpService;
        this.loginSecurityService = loginSecurityService;
        this.smsEnabled = smsEnabled;
        this.localOtpInboxEnabled = localOtpInboxEnabled;
    }

    @Transactional
    public VerificationPendingResponse register(CustomerRegisterRequest request) {
        String phone = normalizePhone(request.phoneNumber());
        String email = request.email() == null || request.email().isBlank()
                ? null : request.email().trim().toLowerCase(Locale.ROOT);
        if (customerRepository.existsByPhoneNumber(phone)) {
            throw new DataConflictException("Phone number already registered");
        }
        if (email != null && customerRepository.existsByEmailIgnoreCase(email)) {
            throw new DataConflictException("Email already registered");
        }
        Customer customer = new Customer();
        customer.setPhoneNumber(phone);
        customer.setEmail(email);
        customer.setPasswordHash(passwordEncoder.encode(request.password()));
        customer = customerRepository.save(customer);
        CustomerPhoneVerification verification = new CustomerPhoneVerification();
        verification.setCustomer(customer);
        verification.setResendWindowStartedAt(Instant.now());
        verification.setResendCount(0);
        String code = newCode();
        verification.setCodeHash(passwordEncoder.encode(code));
        var otpChallenge = otpChallengeService.issue(OtpPurpose.CUSTOMER_PHONE_VERIFICATION,
                customer, null, phone, code, Instant.now().plus(CODE_TTL), 5, 0);
        verification.setExpiresAt(otpChallenge.getExpiresAt());
        verification.setLastSentAt(Instant.now());
        verificationRepository.save(verification);
        log.info("event=customer.registration.started requestId={} customerId={}",
                MDC.get("requestId"), customer.getId());
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent(
                "phone-verification", phone, "Your ManzilFlow verification code is " + code));
        return new VerificationPendingResponse(phone, verification.getExpiresAt());
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public CustomerAuthResponse verifyPhone(CustomerPhoneCodeRequest request) {
        String phone = normalizePhone(request.phoneNumber());
        Customer customer = customerRepository.findByPhoneNumber(phone)
                .orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
        CustomerPhoneVerification verification = verificationRepository.findByCustomer(customer)
                .orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
        if (verification.getExpiresAt().isBefore(Instant.now())
                || verification.getAttempts() >= 5) {
            log.warn("event=customer.phone_verification.rejected requestId={} reason=expired_or_locked",
                    MDC.get("requestId"));
            throw new IllegalArgumentException("Verification code expired or locked");
        }
        if (!otpChallengeService.verifyForCustomer(
                customer, OtpPurpose.CUSTOMER_PHONE_VERIFICATION, request.code())) {
            verification.setAttempts(verification.getAttempts() + 1);
            verificationRepository.save(verification);
            log.warn("event=customer.phone_verification.rejected requestId={} reason=invalid_code attempts={}",
                    MDC.get("requestId"), verification.getAttempts());
            throw new IllegalArgumentException("Invalid verification code");
        }
        customer.setPhoneVerified(true);
        customerRepository.save(customer);
        verificationRepository.delete(verification);
        log.info("event=customer.phone_verification.succeeded requestId={} customerId={}",
                MDC.get("requestId"), customer.getId());
        return authResponse(customer);
    }

    @Transactional
    public void resendVerification(CustomerPhoneRequest request) {
        Customer customer = customerRepository.findByPhoneNumber(normalizePhone(request.phoneNumber()))
                .orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
        if (customer.isPhoneVerified()) {
            throw new DataConflictException("Phone number is already verified");
        }
        CustomerPhoneVerification verification = verificationRepository.findByCustomer(customer)
                .orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
        Instant now = Instant.now();
        if (now.isBefore(verification.getLastSentAt().plus(RESEND_COOLDOWN))) {
            throw new DataConflictException("Please wait before requesting another code");
        }
        if (now.isAfter(verification.getResendWindowStartedAt().plus(RESEND_WINDOW))) {
            verification.setResendWindowStartedAt(now);
            verification.setResendCount(0);
        }
        if (verification.getResendCount() >= 3) {
            throw new DataConflictException("Verification resend limit reached");
        }
        String code = newCode();
        verification.setCodeHash(passwordEncoder.encode(code));
        var otpChallenge = otpChallengeService.issue(OtpPurpose.CUSTOMER_PHONE_VERIFICATION,
                customer, null, customer.getPhoneNumber(), code, now.plus(CODE_TTL),
                5, verification.getResendCount() + 1);
        verification.setExpiresAt(otpChallenge.getExpiresAt());
        verification.setAttempts(0);
        verification.setResendCount(verification.getResendCount() + 1);
        verification.setLastSentAt(now);
        verificationRepository.save(verification);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent(
                "phone-verification", customer.getPhoneNumber(),
                "Your ManzilFlow verification code is " + code));
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public CustomerLoginChallengeResponse login(CustomerLoginRequest request, String remoteAddress) {
        String phone = normalizePhone(request.phoneNumber());
        loginSecurityService.assertAllowed("customer:" + phone, remoteAddress);
        Customer customer = customerRepository.findByPhoneNumber(phone).orElse(null);
        if (customer == null || !customer.isActive() || !customer.isPhoneVerified()
                || !passwordEncoder.matches(request.password(), customer.getPasswordHash())) {
            loginSecurityService.recordFailure("customer:" + phone, remoteAddress);
            log.warn("event=customer.login.failed requestId={} reason=invalid_credentials",
                    MDC.get("requestId"));
            throw new BadCredentialsException("Invalid credentials");
        }
        loginSecurityService.recordSuccess("customer:" + phone, remoteAddress);
        if (!smsEnabled && !localOtpInboxEnabled) {
            throw new com.manzilflow.common.exception.OtpDeliveryUnavailableException(
                    "Configure SMS delivery or enable the local OTP inbox before signing in");
        }
        Instant now = Instant.now();
        if (otpChallengeService.recentIssueCountForCustomer(
                customer, OtpPurpose.CUSTOMER_LOGIN, now.minus(Duration.ofMinutes(15))) >= 5) {
            throw new com.manzilflow.common.exception.RateLimitExceededException(
                    "Login code request limit reached; try again later");
        }
        String code = newCode();
        var challenge = otpChallengeService.issue(OtpPurpose.CUSTOMER_LOGIN,
                customer, null, phone, code, now.plus(Duration.ofMinutes(10)), 5, 0);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent("customer-login", phone,
                "Your ManzilFlow sign-in code is " + code + ". It expires in 10 minutes."));
        log.info("event=customer.login.challenge_issued requestId={} customerId={}",
                MDC.get("requestId"), customer.getId());
        return new CustomerLoginChallengeResponse(phone, challenge.getExpiresAt());
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public CustomerAuthResponse verifyLogin(CustomerPhoneCodeRequest request) {
        Customer customer = customerRepository.findByPhoneNumber(normalizePhone(request.phoneNumber()))
                .filter(value -> value.isActive() && value.isPhoneVerified())
                .orElseThrow(() -> new BadCredentialsException("Invalid sign-in code"));
        if (!otpChallengeService.verifyForCustomer(
                customer, OtpPurpose.CUSTOMER_LOGIN, request.code())) {
            log.warn("event=customer.login.otp_rejected requestId={} customerId={}",
                    MDC.get("requestId"), customer.getId());
            throw new BadCredentialsException("Invalid or expired sign-in code");
        }
        log.info("event=customer.login.succeeded requestId={} customerId={}",
                MDC.get("requestId"), customer.getId());
        return authResponse(customer);
    }

    @Transactional
    public void requestPasswordReset(CustomerPhoneRequest request) {
        customerRepository.findByPhoneNumber(normalizePhone(request.phoneNumber()))
                .filter(customer -> customer.isActive() && customer.isPhoneVerified())
                .ifPresent(customer -> {
                    if (passwordResetRepository.countByCustomerAndCreatedAtAfter(
                            customer, Instant.now().minus(Duration.ofHours(1))) >= 3) {
                        return;
                    }
                    passwordResetRepository.findAllByCustomerAndUsedAtIsNull(customer)
                            .forEach(reset -> reset.setUsedAt(Instant.now()));
                    String token = newCode();
                    Instant now = Instant.now();
                    OtpChallenge otpChallenge = otpChallengeService.issue(
                            OtpPurpose.CUSTOMER_PASSWORD_RESET, customer, null,
                            customer.getPhoneNumber(), token, now.plus(TOKEN_TTL), 5, 0);
                    CustomerPasswordReset reset = new CustomerPasswordReset();
                    reset.setCustomer(customer);
                    reset.setTokenHash(hash(randomToken()));
                    reset.setExpiresAt(otpChallenge.getExpiresAt());
                    reset.setCreatedAt(now);
                    passwordResetRepository.save(reset);
                    eventPublisher.publishEvent(new SensitiveSmsRequestedEvent(
                            "password-reset", customer.getPhoneNumber(),
                            "Your ManzilFlow password reset code is " + token));
                });
        log.info("event=customer.password_reset.requested requestId={}", MDC.get("requestId"));
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public void resetPassword(CustomerPasswordResetRequest request) {
        Customer customer = customerRepository.findByPhoneNumber(normalizePhone(request.phoneNumber()))
                .orElseThrow(() -> new ResourceNotFoundException("Reset request not found"));
        if (!otpChallengeService.verifyForCustomer(
                customer, OtpPurpose.CUSTOMER_PASSWORD_RESET, request.token())) {
            throw new IllegalArgumentException("Invalid or expired reset token");
        }
        CustomerPasswordReset reset = passwordResetRepository.findActiveForCustomer(
                        customer, Instant.now(),
                        org.springframework.data.domain.PageRequest.of(0, 1))
                .stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired reset token"));
        customer.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        customerRepository.save(customer);
        reset.setUsedAt(Instant.now());
        passwordResetRepository.save(reset);
    }

    @Transactional
    public ShipmentInvitationIssueResponse issueShipmentInvitation(
            Authentication authentication, Long shipmentId) {
        User actor = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Shipment shipment = shipmentRepository.findByIdAndCompanyForUpdate(
                        shipmentId, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        requireOpenShipment(shipment);
        if (!normalizePhone(shipment.getCustomerPhone()).matches("\\+[1-9]\\d{7,14}")) {
            throw new IllegalArgumentException("Shipment receiver phone must be in E.164 format");
        }
        Customer matchingCustomer = customerRepository
                .findByPhoneNumber(normalizePhone(shipment.getCustomerPhone()))
                .filter(customer -> customer.isActive() && customer.isPhoneVerified())
                .orElse(null);
        if (matchingCustomer != null) {
            revokePendingInvitations(shipment, actor, null, Instant.now(),
                    "Receiver already has a verified account.");
            boolean newlyLinked = linkShipmentToCustomer(shipment, matchingCustomer);
            if (newlyLinked) {
                recordInvitationEvent(shipment, null, actor, null,
                        CustomerShipmentInvitationEventType.AUTO_LINKED,
                        "Linked to an existing verified customer by receiver phone.");
                log.info("event=shipment.receiver.auto_linked requestId={} actorId={} "
                                + "customerId={} shipmentId={}",
                        MDC.get("requestId"), actor.getId(), matchingCustomer.getId(),
                        shipment.getId());
            }
            return new ShipmentInvitationIssueResponse(true, null);
        }
        Instant now = Instant.now();
        revokePendingInvitations(shipment, actor, null, now,
                "Superseded by a new invitation.");
        String token = randomToken();
        CustomerShipmentInvitation invitation = new CustomerShipmentInvitation();
        invitation.setShipment(shipment);
        invitation.setTokenHash(hash(token));
        invitation.setIssuedBy(actor);
        invitation.setCreatedAt(now);
        invitation.setExpiresAt(now.plus(INVITATION_TTL));
        invitationRepository.save(invitation);
        recordInvitationEvent(shipment, invitation, actor, null,
                CustomerShipmentInvitationEventType.ISSUED,
                "Invitation sent to receiver; expires at " + invitation.getExpiresAt() + ".");
        otpChallengeService.issue(OtpPurpose.SHIPMENT_INVITATION, null, shipment, null,
                normalizePhone(shipment.getCustomerPhone()), token, invitation.getExpiresAt(),
                5, 0);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent(
                "shipment-invitation", normalizePhone(shipment.getCustomerPhone()),
                "Use this one-time code to link shipment " + shipment.getShipmentNumber()
                        + " to your ManzilFlow account: " + token));
        if (shipment.getCustomerEmail() != null) {
            credentialMailer.shipmentInvitation(shipment.getCustomerEmail(),
                    shipment.getCompany().getName(), shipment.getShipmentNumber(), token);
        }
        log.info("event=shipment.invitation.issued requestId={} actorId={} shipmentId={} "
                        + "invitationId={} expiresAt={}",
                MDC.get("requestId"), actor.getId(), shipment.getId(), invitation.getId(),
                invitation.getExpiresAt());
        return new ShipmentInvitationIssueResponse(false, invitation.getExpiresAt());
    }

    @Transactional
    public void updateShipmentReceiverPhone(Authentication authentication, Long shipmentId,
                                            String phoneNumber) {
        User actor = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Shipment shipment = shipmentRepository.findByIdAndCompanyForUpdate(
                        shipmentId, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        requireOpenShipment(shipment);
        String normalizedPhone = normalizePhone(phoneNumber);
        if (shipment.getCustomer() != null
                && !shipment.getCustomerPhone().equals(normalizedPhone)) {
            throw new DataConflictException(
                    "A linked shipment's receiver phone cannot be changed here");
        }
        if (shipment.getCustomerPhone().equals(normalizedPhone)) {
            return;
        }
        Instant now = Instant.now();
        revokePendingInvitations(shipment, actor, null, now,
                "Receiver phone changed; a new invitation is required.");
        shipment.setCustomerPhone(normalizedPhone);
        shipmentRepository.save(shipment);
        autoLinkNewShipment(shipment, actor);
        log.info("event=shipment.receiver_phone.updated requestId={} actorId={} shipmentId={}",
                MDC.get("requestId"), actor.getId(), shipment.getId());
    }

    @Transactional
    public void linkShipment(Authentication authentication, String rawToken) {
        Customer customer = customerRepository.findByPhoneNumber(authentication.getName())
                .filter(value -> value.isActive() && value.isPhoneVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Customer account not found"));
        CustomerShipmentInvitation invitation = invitationRepository
                .findValidForUpdate(hash(rawToken), Instant.now())
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired invitation"));
        Shipment shipment = invitation.getShipment();
        if (!normalizePhone(shipment.getCustomerPhone()).equals(customer.getPhoneNumber())) {
            throw new IllegalArgumentException("Invitation was issued to a different phone number");
        }
        linkShipmentToCustomer(shipment, customer);
        invitation.setUsedAt(Instant.now());
        invitationRepository.save(invitation);
        otpChallengeService.consumeShipmentInvitation(shipment, rawToken);
        recordInvitationEvent(shipment, invitation, null, customer,
                CustomerShipmentInvitationEventType.LINKED,
                "Receiver linked the shipment using the invitation token.");
        log.info("event=customer.shipment_linked requestId={} customerId={} shipmentId={}",
                MDC.get("requestId"), customer.getId(), shipment.getId());
    }

    @Transactional
    public boolean autoLinkNewShipment(Shipment shipment, User actor) {
        Customer customer = customerRepository
                .findByPhoneNumber(normalizePhone(shipment.getCustomerPhone()))
                .filter(value -> value.isActive() && value.isPhoneVerified())
                .orElse(null);
        if (customer == null) {
            return false;
        }
        boolean newlyLinked = linkShipmentToCustomer(shipment, customer);
        if (newlyLinked) {
            recordInvitationEvent(shipment, null, actor, null,
                    CustomerShipmentInvitationEventType.AUTO_LINKED,
                    "Linked automatically to an existing verified customer by receiver phone.");
            log.info("event=shipment.receiver.auto_linked requestId={} actorId={} "
                            + "customerId={} shipmentId={}",
                    MDC.get("requestId"), actor.getId(), customer.getId(), shipment.getId());
        }
        return true;
    }

    @Transactional
    public void autoLinkCustomerShipments(Customer customer) {
        if (!customer.isActive() || !customer.isPhoneVerified()) {
            return;
        }
        for (Shipment candidate :
                shipmentRepository.findAllByCustomerPhoneAndCustomerIsNullOrderByCreatedAtDesc(
                        customer.getPhoneNumber())) {
            shipmentRepository.findByIdAndCustomerPhoneAndCustomerIsNullForUpdate(
                            candidate.getId(), customer.getPhoneNumber())
                    .ifPresent(shipment -> {
                        boolean newlyLinked = linkShipmentToCustomer(shipment, customer);
                        if (newlyLinked) {
                            revokePendingInvitations(shipment, null, customer, Instant.now(),
                                    "Receiver linked automatically by verified phone.");
                            recordInvitationEvent(shipment, null, null, customer,
                                    CustomerShipmentInvitationEventType.AUTO_LINKED,
                                    "Linked automatically when the verified receiver opened "
                                            + "their shipment list.");
                            log.info("event=shipment.receiver.auto_linked requestId={} "
                                            + "customerId={} shipmentId={}",
                                    MDC.get("requestId"), customer.getId(), shipment.getId());
                        }
                    });
        }
    }

    @Transactional
    public void autoLinkCustomerShipment(Customer customer, Long shipmentId) {
        if (!customer.isActive() || !customer.isPhoneVerified()) {
            return;
        }
        shipmentRepository.findByIdAndCustomerPhoneAndCustomerIsNullForUpdate(
                        shipmentId, customer.getPhoneNumber())
                .ifPresent(shipment -> {
                    boolean newlyLinked = linkShipmentToCustomer(shipment, customer);
                    if (newlyLinked) {
                        revokePendingInvitations(shipment, null, customer, Instant.now(),
                                "Receiver linked automatically by verified phone.");
                        recordInvitationEvent(shipment, null, null, customer,
                                CustomerShipmentInvitationEventType.AUTO_LINKED,
                                "Linked automatically when the verified receiver opened "
                                        + "the shipment notification.");
                        log.info("event=shipment.receiver.auto_linked requestId={} "
                                        + "customerId={} shipmentId={}",
                                MDC.get("requestId"), customer.getId(), shipment.getId());
                    }
                });
    }

    @Transactional(readOnly = true)
    public java.util.List<CustomerShipmentInvitationEventResponse> shipmentInvitationEvents(
            Authentication authentication, Long shipmentId) {
        User actor = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (actor.getRole() != Role.COMPANY_ADMIN && actor.getRole() != Role.DISPATCHER) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Only administrators and dispatchers can view invitation logs");
        }
        Shipment shipment = shipmentRepository.findByIdAndCompany(shipmentId, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        return invitationEventRepository
                .findAllByShipmentOrderByOccurredAtDescIdDesc(shipment).stream()
                .map(CustomerShipmentInvitationEventResponse::from)
                .toList();
    }

    private boolean linkShipmentToCustomer(Shipment shipment, Customer customer) {
        if (shipment.getCustomer() != null) {
            if (!shipment.getCustomer().getId().equals(customer.getId())) {
                throw new DataConflictException(
                        "Shipment is already linked to another customer");
            }
            return false;
        }
        shipment.setCustomer(customer);
        shipmentRepository.save(shipment);
        if (shipment.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY) {
            customerDeliveryOtpService.createForOutForDelivery(shipment);
        }
        return true;
    }

    private void revokePendingInvitations(Shipment shipment, User actorUser,
                                          Customer actorCustomer, Instant now, String reason) {
        invitationRepository.findAllByShipmentAndUsedAtIsNullAndRevokedAtIsNull(shipment)
                .forEach(invitation -> {
                    invitation.setRevokedAt(now);
                    recordInvitationEvent(shipment, invitation, actorUser, actorCustomer,
                            CustomerShipmentInvitationEventType.REVOKED, reason);
                });
    }

    private void recordInvitationEvent(Shipment shipment,
                                       CustomerShipmentInvitation invitation,
                                       User actorUser,
                                       Customer actorCustomer,
                                       CustomerShipmentInvitationEventType eventType,
                                       String detail) {
        CustomerShipmentInvitationEvent event = new CustomerShipmentInvitationEvent();
        event.setShipment(shipment);
        event.setInvitation(invitation);
        event.setActorUser(actorUser);
        event.setActorCustomer(actorCustomer);
        event.setEventType(eventType);
        event.setDetail(detail);
        event.setOccurredAt(Instant.now());
        invitationEventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public Customer currentCustomer(Authentication authentication) {
        return customerRepository.findByPhoneNumber(authentication.getName())
                .filter(value -> value.isActive() && value.isPhoneVerified())
                .orElseThrow(() -> new ResourceNotFoundException("Customer account not found"));
    }

    private CustomerAuthResponse authResponse(Customer customer) {
        return new CustomerAuthResponse(
                jwtService.generateToken(customer.getPhoneNumber()),
                customer.getPhoneNumber(), "CUSTOMER");
    }

    private static String normalizePhone(String phone) {
        String normalized = phone.replaceAll("[\\s()-]", "");
        if (!normalized.matches("\\+[1-9]\\d{7,14}")) {
            throw new IllegalArgumentException("Phone number must use E.164 format");
        }
        return normalized;
    }

    private static String newCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private void requireOpenShipment(Shipment shipment) {
        if (shipment.getStatus() == ShipmentStatus.DELIVERED
                || shipment.getStatus() == ShipmentStatus.CANCELLED) {
            throw new IllegalArgumentException("Receiver details are locked for a "
                    + shipment.getStatus().name().toLowerCase(java.util.Locale.ROOT)
                    + " shipment");
        }
    }
}
