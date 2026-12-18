package com.manzilflow.ondemand.entity;

import java.time.Instant;
import jakarta.persistence.*;

@Entity
@Table(name = "go_chat_messages", indexes = @Index(name = "idx_go_chat_order_created", columnList = "order_id, created_at"))
public class GoChatMessage {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "order_id", nullable = false) private GoOrder order;
    @Column(name = "sender_type", nullable = false, length = 12) private String senderType;
    @Column(name = "sender_id", nullable = false) private Long senderId;
    @Column(name = "sender_name", nullable = false, length = 120) private String senderName;
    @Column(nullable = false, length = 1000) private String message;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @PrePersist void onCreate() { createdAt = Instant.now(); }
    public Long getId() { return id; }
    public GoOrder getOrder() { return order; }
    public void setOrder(GoOrder order) { this.order = order; }
    public String getSenderType() { return senderType; }
    public void setSenderType(String senderType) { this.senderType = senderType; }
    public Long getSenderId() { return senderId; }
    public void setSenderId(Long senderId) { this.senderId = senderId; }
    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public Instant getCreatedAt() { return createdAt; }
}