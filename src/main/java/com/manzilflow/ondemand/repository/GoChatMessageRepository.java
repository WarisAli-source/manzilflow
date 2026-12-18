package com.manzilflow.ondemand.repository;

import java.util.List;
import com.manzilflow.ondemand.entity.GoChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoChatMessageRepository extends JpaRepository<GoChatMessage, Long> {
    List<GoChatMessage> findTop100ByOrder_IdOrderByCreatedAtDesc(Long orderId);
}