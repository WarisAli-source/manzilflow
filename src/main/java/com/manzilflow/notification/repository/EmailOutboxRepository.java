package com.manzilflow.notification.repository;

import java.time.Instant;
import java.util.List;

import com.manzilflow.notification.entity.EmailOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> {
    List<EmailOutbox> findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(String status, Instant now);
    List<EmailOutbox> findTop100ByOrderByIdDesc();
}
