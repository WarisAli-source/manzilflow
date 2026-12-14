package com.manzilflow.customer.entity;

import com.manzilflow.common.entity.AuditableEntity;
import java.time.Instant;

import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "otp_challenges")
public class OtpChallenge extends AuditableEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private OtpPurpose purpose;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shipment_id")
    private Shipment shipment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 320)
    private String recipient;

    @Column(name = "code_hash", nullable = false, length = 100)
    private String codeHash;

    @Column(name = "hash_algorithm", nullable = false, length = 12)
    private String hashAlgorithm = "BCRYPT";

    @Column(name = "code_ciphertext", columnDefinition = "text")
    private String codeCiphertext;

    @Column(name = "local_code", length = 128)
    private String localCode;

    /** Readable code, stored only when explicitly switched on. */
    @Column(name = "plain_code", length = 128)
    private String plainCode;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "resend_count", nullable = false)
    private int resendCount;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "last_sent_at", nullable = false)
    private Instant lastSentAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "invalidated_at")
    private Instant invalidatedAt;
}
