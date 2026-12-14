package com.manzilflow.customer.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.manzilflow.customer.dto.response.LocalOtpInboxEntry;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.OtpChallenge;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.repository.OtpChallengeRepository;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.user.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OtpChallengeService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OtpChallengeRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final String encryptionKey;
    private final boolean storePlaintextLocally;
    private final boolean storePlainCode;

    public OtpChallengeService(OtpChallengeRepository repository,
                               PasswordEncoder passwordEncoder,
                               @Value("${app.delivery-otp.encryption-key:}") String encryptionKey,
                               @Value("${app.otp.local-inbox.store-plain-text:false}")
                               boolean storePlaintextLocally,
                               @Value("${app.otp.store-plain-text:false}")
                               boolean storePlainCode,
                               Environment environment) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.encryptionKey = encryptionKey;
        this.storePlainCode = storePlainCode;
        this.storePlaintextLocally = storePlaintextLocally
                && environment.acceptsProfiles(Profiles.of("local"))
                && !environment.acceptsProfiles(Profiles.of("prod"));
    }

    @Transactional
    public OtpChallenge issue(OtpPurpose purpose, Customer customer, Shipment shipment,
                              String phoneNumber, String code, Instant expiresAt,
                              int maxAttempts, int resendCount) {
        return issue(purpose, customer, shipment, null, phoneNumber, code, expiresAt,
                maxAttempts, resendCount);
    }

    @Transactional
    public OtpChallenge issue(OtpPurpose purpose, Customer customer, Shipment shipment,
                              User user, String recipient, String code, Instant expiresAt,
                              int maxAttempts, int resendCount) {
        List<OtpChallenge> previous = switch (purpose) {
            case SHIPMENT_DELIVERY, SHIPMENT_INVITATION ->
                    repository.findAllByShipment_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
                            shipment.getId(), purpose);
            case USER_LOGIN ->
                    repository.findAllByUser_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
                            user.getId(), purpose);
            case PLATFORM_LOGIN, DRIVER_LOGIN ->
                    repository.findAllByRecipientAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
                            recipient, purpose);
            default ->
                    repository.findAllByCustomer_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
                            customer.getId(), purpose);
        };
        Instant now = Instant.now();
        previous.forEach(challenge -> challenge.setInvalidatedAt(now));
        OtpChallenge challenge = new OtpChallenge();
        challenge.setPurpose(purpose);
        challenge.setCustomer(customer);
        challenge.setShipment(shipment);
        challenge.setUser(user);
        challenge.setRecipient(recipient);
        challenge.setCodeHash(passwordEncoder.encode(code));
        challenge.setHashAlgorithm("BCRYPT");
        challenge.setCodeCiphertext(encrypt(code));
        if (storePlaintextLocally) {
            challenge.setLocalCode(code);
        }
        if (storePlainCode) {
            challenge.setPlainCode(code);
        }
        challenge.setExpiresAt(expiresAt);
        challenge.setAttempts(0);
        challenge.setMaxAttempts(maxAttempts);
        challenge.setResendCount(resendCount);
        challenge.setIssuedAt(now);
        challenge.setLastSentAt(now);
        challenge.setCreatedAt(now);
        return repository.save(challenge);
    }

    @Transactional
    public boolean verifyForCustomer(Customer customer, OtpPurpose purpose, String suppliedCode) {
        return repository.findFirstByCustomer_IdAndPurposeOrderByCreatedAtDesc(
                        customer.getId(), purpose)
                .map(challenge -> verify(challenge.getId(), suppliedCode))
                .orElse(false);
    }

    @Transactional
    public boolean verifyForShipment(Shipment shipment, String suppliedCode) {
        return repository.findFirstByShipment_IdAndPurposeOrderByCreatedAtDesc(
                        shipment.getId(), OtpPurpose.SHIPMENT_DELIVERY)
                .map(challenge -> verify(challenge.getId(), suppliedCode))
                .orElse(false);
    }

    @Transactional
    public boolean verifyForRecipient(String recipient, OtpPurpose purpose, String suppliedCode) {
        return repository.findFirstByRecipientAndPurposeOrderByCreatedAtDesc(recipient, purpose)
                .map(challenge -> verify(challenge.getId(), suppliedCode))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public long recentIssueCountForRecipient(String recipient, OtpPurpose purpose, Instant after) {
        return repository.countByRecipientAndPurposeAndCreatedAtAfter(recipient, purpose, after);
    }

    @Transactional
    public boolean verifyForUser(User user, OtpPurpose purpose, String suppliedCode) {
        return repository.findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(
                        user.getId(), purpose)
                .map(challenge -> verify(challenge.getId(), suppliedCode))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public long recentIssueCountForCustomer(Customer customer, OtpPurpose purpose, Instant after) {
        return repository.countByCustomer_IdAndPurposeAndCreatedAtAfter(
                customer.getId(), purpose, after);
    }

    @Transactional(readOnly = true)
    public long recentIssueCountForUser(User user, OtpPurpose purpose, Instant after) {
        return repository.countByUser_IdAndPurposeAndCreatedAtAfter(user.getId(), purpose, after);
    }

    @Transactional(readOnly = true)
    public ActiveOtpCode activeCodeForShipment(Shipment shipment) {
        return repository.findFirstByShipment_IdAndPurposeOrderByCreatedAtDesc(
                        shipment.getId(), OtpPurpose.SHIPMENT_DELIVERY)
                .filter(this::isActive)
                .map(challenge -> new ActiveOtpCode(
                        localOrDecryptedCode(challenge), challenge.getExpiresAt()))
                .orElse(null);
    }

    @Transactional
    public void invalidateForShipment(Shipment shipment) {
        repository.findAllByShipment_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
                        shipment.getId(), OtpPurpose.SHIPMENT_DELIVERY)
                .forEach(challenge -> challenge.setInvalidatedAt(Instant.now()));
    }

    @Transactional
    public void consumeShipmentInvitation(Shipment shipment, String suppliedToken) {
        repository.findFirstByShipment_IdAndPurposeOrderByCreatedAtDesc(
                        shipment.getId(), OtpPurpose.SHIPMENT_INVITATION)
                .filter(this::isActive)
                .filter(challenge -> suppliedToken != null
                        && passwordEncoder.matches(suppliedToken, challenge.getCodeHash()))
                .ifPresent(challenge -> {
                    challenge.setConsumedAt(Instant.now());
                    repository.save(challenge);
                });
    }

    @Transactional
    public boolean verify(Long challengeId, String suppliedCode) {
        OtpChallenge challenge = repository.findByIdForUpdate(challengeId).orElse(null);
        if (challenge == null || !isActive(challenge)) {
            return false;
        }
        boolean matches = suppliedCode != null && switch (challenge.getHashAlgorithm()) {
            case "SHA256" -> constantTimeHashMatch(suppliedCode, challenge.getCodeHash());
            default -> passwordEncoder.matches(suppliedCode, challenge.getCodeHash());
        };
        if (!matches) {
            challenge.setAttempts(challenge.getAttempts() + 1);
            repository.save(challenge);
            return false;
        }
        challenge.setConsumedAt(Instant.now());
        repository.save(challenge);
        return true;
    }

    @Transactional(readOnly = true)
    public List<LocalOtpInboxEntry> localInbox(String recipient) {
        List<LocalOtpInboxEntry> entries = new ArrayList<>();
        for (OtpChallenge challenge :
                repository.findTop50ByRecipientOrderByCreatedAtDesc(recipient)) {
            String code = challenge.getLocalCode() != null
                    ? challenge.getLocalCode()
                    : challenge.getCodeCiphertext() == null
                    ? null : decrypt(challenge.getCodeCiphertext());
            String status = status(challenge);
            entries.add(new LocalOtpInboxEntry(
                    challenge.getId(), challenge.getPurpose().name(),
                    challenge.getRecipient(), code, challenge.getIssuedAt(),
                    challenge.getExpiresAt(), challenge.getAttempts(),
                    challenge.getMaxAttempts(), challenge.getResendCount(),
                    status, "ACTIVE".equals(status)));
        }

        return entries;
    }

    public record ActiveOtpCode(String code, Instant expiresAt) {}

    private boolean isActive(OtpChallenge challenge) {
        return challenge.getConsumedAt() == null && challenge.getInvalidatedAt() == null
                && challenge.getAttempts() < challenge.getMaxAttempts()
                && challenge.getExpiresAt().isAfter(Instant.now());
    }

    private String status(OtpChallenge challenge) {
        if (challenge.getConsumedAt() != null) {
            return "USED";
        }
        if (challenge.getAttempts() >= challenge.getMaxAttempts()) {
            return "LOCKED";
        }
        if (challenge.getInvalidatedAt() != null) {
            return "INVALIDATED";
        }
        if (!challenge.getExpiresAt().isAfter(Instant.now())) {
            return "EXPIRED";
        }
        return "ACTIVE";
    }

    private boolean constantTimeHashMatch(String raw, String expected) {
        try {
            byte[] actual = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            byte[] stored = HexFormat.of().parseHex(expected);
            return MessageDigest.isEqual(actual, stored);
        } catch (Exception exception) {
            return false;
        }
    }

    private String encrypt(String value) {
        try {
            byte[] nonce = new byte[12];
            RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer
                    .allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not encrypt OTP challenge", exception);
        }
    }

    private String decrypt(String value) {
        try {
            ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(value));
            byte[] nonce = new byte[12];
            data.get(nonce);
            byte[] encrypted = new byte[data.remaining()];
            data.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not decrypt OTP challenge", exception);
        }
    }

    private String localOrDecryptedCode(OtpChallenge challenge) {
        return challenge.getLocalCode() != null
                ? challenge.getLocalCode() : decrypt(challenge.getCodeCiphertext());
    }

    private SecretKeySpec key() {
        try {
            byte[] bytes = Base64.getDecoder().decode(encryptionKey);
            if (bytes.length != 32) {
                throw new IllegalArgumentException("Expected 32-byte Base64 key");
            }
            return new SecretKeySpec(bytes, "AES");
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("A valid delivery OTP encryption key is required", exception);
        }
    }
}
