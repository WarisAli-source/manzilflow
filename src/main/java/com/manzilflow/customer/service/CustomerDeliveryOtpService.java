package com.manzilflow.customer.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.OtpChallenge;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.entity.ShipmentDeliveryOtp;
import com.manzilflow.customer.entity.ShipmentDeliveryOtpAudit;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.customer.repository.ShipmentDeliveryOtpAuditRepository;
import com.manzilflow.customer.repository.ShipmentDeliveryOtpRepository;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.User;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerDeliveryOtpService {
    private static final Duration OTP_TTL = Duration.ofHours(6);
    private static final Duration RESEND_WINDOW = Duration.ofHours(24);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShipmentDeliveryOtpRepository otpRepository;
    private final ShipmentDeliveryOtpAuditRepository auditRepository;
    private final ShipmentRepository shipmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final OtpChallengeService otpChallengeService;

    public CustomerDeliveryOtpService(
            ShipmentDeliveryOtpRepository otpRepository,
            ShipmentDeliveryOtpAuditRepository auditRepository,
            ShipmentRepository shipmentRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            OtpChallengeService otpChallengeService) {
        this.otpRepository = otpRepository;
        this.auditRepository = auditRepository;
        this.shipmentRepository = shipmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.otpChallengeService = otpChallengeService;
    }

    @Transactional
    public void createForOutForDelivery(Shipment shipment) {
        Customer customer = shipment.getCustomer();
        if (customer == null) {
            return;
        }
        if (!customer.isActive() || !customer.isPhoneVerified()
                || !normalizePhone(shipment.getCustomerPhone()).equals(customer.getPhoneNumber())) {
            throw new IllegalArgumentException(
                    "Shipment receiver must have a verified linked customer account");
        }
        ShipmentDeliveryOtp otp = otpRepository.findByShipment(shipment)
                .orElseGet(ShipmentDeliveryOtp::new);
        otp.setShipment(shipment);
        otp.setResendCount(0);
        otp.setResendWindowStartedAt(Instant.now());
        setNewCode(otp, shipment, "delivery-otp");
    }

    @Transactional
    public void resend(Customer customer, Long shipmentId) {
        Shipment shipment = shipmentRepository.findByIdAndCustomerForUpdate(
                        shipmentId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (shipment.getStatus() != ShipmentStatus.OUT_FOR_DELIVERY) {
            throw new IllegalArgumentException("Delivery code is not available for this shipment");
        }
        ShipmentDeliveryOtp otp = otpRepository.findByShipmentForUpdate(shipment)
                .orElseThrow(() -> new IllegalArgumentException("Delivery code is not available"));
        Instant now = Instant.now();
        if (otp.getVerifiedAt() != null) {
            throw new IllegalArgumentException("Delivery code has already been used");
        }
        if (now.isBefore(otp.getLastSentAt().plus(RESEND_COOLDOWN))) {
            throw new IllegalArgumentException("Please wait before requesting another code");
        }
        if (now.isAfter(otp.getResendWindowStartedAt().plus(RESEND_WINDOW))) {
            otp.setResendWindowStartedAt(now);
            otp.setResendCount(0);
        }
        if (otp.getResendCount() >= 3) {
            throw new IllegalArgumentException("Delivery code resend limit reached");
        }
        otp.setResendCount(otp.getResendCount() + 1);
        setNewCode(otp, shipment, "delivery-otp");
    }

    @Transactional
    public ActiveDeliveryCode getActiveCode(Shipment shipment) {
        if (shipment.getStatus() != ShipmentStatus.OUT_FOR_DELIVERY) {
            return null;
        }
        OtpChallengeService.ActiveOtpCode code =
                otpChallengeService.activeCodeForShipment(shipment);
        return code == null ? null : new ActiveDeliveryCode(code.code(), code.expiresAt());
    }

    @Transactional(noRollbackFor = InvalidDeliveryOtpException.class)
    public void verifyForDelivery(Shipment shipment, String suppliedCode, User actor) {
        ShipmentDeliveryOtp otp = otpRepository.findByShipmentForUpdate(shipment)
                .orElseThrow(() -> new InvalidDeliveryOtpException("Valid delivery code required"));
        Instant now = Instant.now();
        if (otp.getVerifiedAt() != null || otp.getInvalidatedAt() != null
                || !otp.getExpiresAt().isAfter(now) || otp.getAttempts() >= 5) {
            if (!otp.getExpiresAt().isAfter(now) && otp.getInvalidatedAt() == null) {
                otp.setInvalidatedAt(now);
            }
            audit(shipment, actor, "REJECTED");
            otpRepository.save(otp);
            throw new InvalidDeliveryOtpException("Delivery code is expired or unavailable");
        }
        if (!otpChallengeService.verifyForShipment(shipment, suppliedCode)) {
            otp.setAttempts(otp.getAttempts() + 1);
            if (otp.getAttempts() >= 5) {
                otp.setInvalidatedAt(now);
            }
            otpRepository.save(otp);
            audit(shipment, actor, "FAILED");
            throw new InvalidDeliveryOtpException("Invalid delivery code");
        }
        otp.setVerifiedAt(now);
        otp.setVerifiedBy(actor);
        otp.setInvalidatedAt(now);
        otpRepository.save(otp);
        audit(shipment, actor, "VERIFIED");
    }

    @Transactional
    public void invalidateForStatusChange(Shipment shipment, User actor, String event) {
        otpRepository.findByShipmentForUpdate(shipment).ifPresent(otp -> {
            if (otp.getVerifiedAt() == null && otp.getInvalidatedAt() == null) {
                otp.setInvalidatedAt(Instant.now());
                otp.setUpdatedAt(Instant.now());
                otpRepository.save(otp);
                otpChallengeService.invalidateForShipment(shipment);
                audit(shipment, actor, event);
            }
        });
    }

    private void setNewCode(ShipmentDeliveryOtp otp, Shipment shipment, String eventType) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        Instant now = Instant.now();
        OtpChallenge challenge = otpChallengeService.issue(
                OtpPurpose.SHIPMENT_DELIVERY, shipment.getCustomer(), shipment,
                shipment.getCustomer() == null ? normalizePhone(shipment.getCustomerPhone())
                        : shipment.getCustomer().getPhoneNumber(),
                code, now.plus(OTP_TTL), 5, otp.getResendCount());
        otp.setCodeCiphertext(challenge.getCodeCiphertext());
        otp.setCodeHash(passwordEncoder.encode(code));
        otp.setExpiresAt(now.plus(OTP_TTL));
        otp.setAttempts(0);
        otp.setLastSentAt(now);
        otp.setInvalidatedAt(null);
        otp.setVerifiedAt(null);
        otp.setVerifiedBy(null);
        if (otp.getCreatedAt() == null) {
            otp.setCreatedAt(now);
        }
        otp.setUpdatedAt(now);
        otpRepository.save(otp);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent(eventType,
                shipment.getCustomer() == null ? normalizePhone(shipment.getCustomerPhone())
                        : shipment.getCustomer().getPhoneNumber(),
                "Your ManzilFlow delivery code for " + shipment.getShipmentNumber()
                        + " is " + code + ". It expires in "
                        + OTP_TTL.toHours() + " hours."));
    }

    private void audit(Shipment shipment, User actor, String event) {
        ShipmentDeliveryOtpAudit audit = new ShipmentDeliveryOtpAudit();
        audit.setShipment(shipment);
        audit.setActor(actor);
        audit.setEvent(event);
        audit.setOccurredAt(Instant.now());
        auditRepository.save(audit);
    }

    private static String normalizePhone(String phone) {
        return phone.replaceAll("[\\s()-]", "");
    }

    public record ActiveDeliveryCode(String code, Instant expiresAt) {}
}
