package com.manzilflow.customer.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.OtpChallenge;
import com.manzilflow.customer.entity.OtpPurpose;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, Long> {
    List<OtpChallenge> findAllByCustomer_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
            Long customerId, OtpPurpose purpose);

    List<OtpChallenge> findAllByShipment_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
            Long shipmentId, OtpPurpose purpose);

    List<OtpChallenge> findAllByUser_IdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
            Long userId, OtpPurpose purpose);

    Optional<OtpChallenge> findFirstByCustomer_IdAndPurposeOrderByCreatedAtDesc(
            Long customerId, OtpPurpose purpose);

    Optional<OtpChallenge> findFirstByShipment_IdAndPurposeOrderByCreatedAtDesc(
            Long shipmentId, OtpPurpose purpose);

    Optional<OtpChallenge> findFirstByRecipientAndPurposeOrderByCreatedAtDesc(
            String recipient, OtpPurpose purpose);

    long countByRecipientAndPurposeAndCreatedAtAfter(String recipient, OtpPurpose purpose,
                                                     Instant after);

    Optional<OtpChallenge> findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(
            Long userId, OtpPurpose purpose);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OtpChallenge o where o.id = :id")
    Optional<OtpChallenge> findByIdForUpdate(@Param("id") Long id);

    List<OtpChallenge> findTop50ByRecipientOrderByCreatedAtDesc(String recipient);

    long countByCustomer_IdAndPurposeAndCreatedAtAfter(Long customerId,
                                                       OtpPurpose purpose,
                                                       java.time.Instant after);

    long countByUser_IdAndPurposeAndCreatedAtAfter(Long userId,
                                                   OtpPurpose purpose,
                                                   java.time.Instant after);

    List<OtpChallenge> findAllByRecipientAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNull(
            String recipient, OtpPurpose purpose);
}
