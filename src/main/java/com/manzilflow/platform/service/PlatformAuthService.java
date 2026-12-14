package com.manzilflow.platform.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

import com.manzilflow.common.exception.OtpDeliveryUnavailableException;
import com.manzilflow.common.exception.RateLimitExceededException;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.platform.dto.PlatformDtos.Session;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Phone and one-time-code sign-in for the platform owner; there is no password. */
@Service
public class PlatformAuthService {

    private static final Logger log = LoggerFactory.getLogger(PlatformAuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PlatformAccess platformAccess;
    private final OtpChallengeService otpChallengeService;
    private final LoginSecurityService loginSecurityService;
    private final JwtService jwtService;
    private final ApplicationEventPublisher eventPublisher;
    private final boolean smsEnabled;
    private final boolean localOtpInboxEnabled;

    public PlatformAuthService(PlatformAccess platformAccess,
                               OtpChallengeService otpChallengeService,
                               LoginSecurityService loginSecurityService,
                               JwtService jwtService,
                               ApplicationEventPublisher eventPublisher,
                               @Value("${app.notifications.sms-enabled:false}") boolean smsEnabled,
                               @Value("${app.otp.local-inbox.enabled:false}")
                               boolean localOtpInboxEnabled) {
        this.platformAccess = platformAccess;
        this.otpChallengeService = otpChallengeService;
        this.loginSecurityService = loginSecurityService;
        this.jwtService = jwtService;
        this.eventPublisher = eventPublisher;
        this.smsEnabled = smsEnabled;
        this.localOtpInboxEnabled = localOtpInboxEnabled;
    }

    /** Answers the same way for every number so the owner's number cannot be discovered. */
    @Transactional
    public void requestCode(String phoneNumber, String remoteAddress) {
        loginSecurityService.assertAllowed(key(phoneNumber), remoteAddress);
        if (!smsEnabled && !localOtpInboxEnabled) {
            throw new OtpDeliveryUnavailableException(
                    "Configure SMS delivery before signing in");
        }
        if (!platformAccess.isAllowed(phoneNumber)) {
            log.warn("event=platform.login.rejected reason=unknown_number");
            return;
        }
        Instant now = Instant.now();
        if (otpChallengeService.recentIssueCountForRecipient(phoneNumber,
                OtpPurpose.PLATFORM_LOGIN, now.minus(Duration.ofMinutes(15))) >= 5) {
            // Stay silent here too: an error would confirm that the number is registered.
            log.warn("event=platform.login.rejected reason=code_limit");
            return;
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        otpChallengeService.issue(OtpPurpose.PLATFORM_LOGIN, null, null, null,
                phoneNumber, code, now.plus(Duration.ofMinutes(10)), 5, 0);
        eventPublisher.publishEvent(new SensitiveSmsRequestedEvent("platform-login", phoneNumber,
                "Your ManzilFlow super admin code is " + code + ". It expires in 10 minutes."));
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Session verify(String phoneNumber, String code, String remoteAddress) {
        loginSecurityService.assertAllowed(key(phoneNumber), remoteAddress);
        if (!platformAccess.isAllowed(phoneNumber) || !otpChallengeService.verifyForRecipient(
                phoneNumber, OtpPurpose.PLATFORM_LOGIN, code)) {
            loginSecurityService.recordFailure(key(phoneNumber), remoteAddress);
            log.warn("event=platform.login.failed");
            throw new BadCredentialsException("Invalid or expired sign-in code");
        }
        loginSecurityService.recordSuccess(key(phoneNumber), remoteAddress);
        log.info("event=platform.login.succeeded");
        return new Session(jwtService.generateToken(PlatformAccess.PRINCIPAL_PREFIX + phoneNumber),
                phoneNumber, "SUPER_ADMIN");
    }

    private String key(String phoneNumber) {
        return PlatformAccess.PRINCIPAL_PREFIX + phoneNumber;
    }
}
