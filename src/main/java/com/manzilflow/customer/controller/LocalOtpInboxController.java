package com.manzilflow.customer.controller;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import com.manzilflow.customer.dto.response.LocalOtpInboxEntry;
import com.manzilflow.customer.service.OtpChallengeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("local")
@ConditionalOnProperty(name = "app.otp.local-inbox.enabled", havingValue = "true")
public class LocalOtpInboxController {
    private final OtpChallengeService otpChallengeService;
    private final String accessKey;

    public LocalOtpInboxController(
            OtpChallengeService otpChallengeService,
            @Value("${app.otp.local-inbox.access-key:}") String accessKey) {
        this.otpChallengeService = otpChallengeService;
        this.accessKey = accessKey;
    }

    @GetMapping("/api/v1/local/otp-inbox")
    public List<LocalOtpInboxEntry> list(
            @RequestParam String recipient,
            @RequestHeader("X-Local-OTP-Key") String suppliedKey,
            HttpServletRequest request) {
        requireLoopback(request.getRemoteAddr());
        if (accessKey.length() < 32 || !MessageDigest.isEqual(
                accessKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8))) {
            throw new AccessDeniedException("Local OTP inbox is not enabled");
        }
        return otpChallengeService.localInbox(recipient);
    }

    private void requireLoopback(String remoteAddress) {
        try {
            if (!InetAddress.getByName(remoteAddress).isLoopbackAddress()) {
                throw new AccessDeniedException("Local OTP inbox accepts loopback requests only");
            }
        } catch (java.net.UnknownHostException exception) {
            throw new AccessDeniedException("Could not verify local request origin");
        }
    }
}
