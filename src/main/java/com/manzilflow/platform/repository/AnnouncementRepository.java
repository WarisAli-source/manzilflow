package com.manzilflow.platform.repository;

import com.manzilflow.platform.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {
    java.util.List<Announcement> findAllByOrderByCreatedAtDesc();
    java.util.List<Announcement> findAllByActiveTrueOrderByCreatedAtDesc();
}
