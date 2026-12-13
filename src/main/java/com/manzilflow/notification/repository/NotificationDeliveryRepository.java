package com.manzilflow.notification.repository;

import java.util.Optional;
import java.util.List;

import com.manzilflow.notification.entity.NotificationDelivery;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDeliveryRepository
        extends JpaRepository<NotificationDelivery, Long> {

    Optional<NotificationDelivery> findByEventKeyAndChannel(String eventKey, String channel);

    List<NotificationDelivery> findTop50ByStatusAndAttemptsLessThanOrderByUpdatedAtAsc(
            String status, int maxAttempts);
}
