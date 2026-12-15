package com.manzilflow.platform.repository;

import com.manzilflow.platform.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformAuditLogRepository extends JpaRepository<PlatformAuditLog, Long> {
    java.util.List<PlatformAuditLog> findTop200ByOrderByCreatedAtDesc();
    java.util.List<PlatformAuditLog> findTop100ByCompanyIdOrderByCreatedAtDesc(Long companyId);
}
