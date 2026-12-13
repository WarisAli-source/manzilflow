package com.manzilflow.customer.event;

public record SensitiveEmailRequestedEvent(String eventType, String email, String message) {}
