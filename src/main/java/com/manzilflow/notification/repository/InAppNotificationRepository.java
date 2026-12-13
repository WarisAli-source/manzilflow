package com.manzilflow.notification.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.notification.entity.InAppNotification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InAppNotificationRepository extends JpaRepository<InAppNotification, Long> {
    List<InAppNotification> findTop50ByRecipientUser_IdOrderByCreatedAtDesc(Long userId);

    List<InAppNotification> findTop50ByRecipientCustomer_IdOrderByCreatedAtDesc(
            Long customerId);

    long countByRecipientUser_IdAndReadAtIsNull(Long userId);

    long countByRecipientCustomer_IdAndReadAtIsNull(Long customerId);

    Optional<InAppNotification> findByIdAndRecipientUser_Id(Long id, Long userId);

    Optional<InAppNotification> findByIdAndRecipientCustomer_Id(Long id, Long customerId);

    List<InAppNotification> findAllByRecipientUser_IdAndReadAtIsNull(Long userId);

    List<InAppNotification> findAllByRecipientCustomer_IdAndReadAtIsNull(Long customerId);
}
