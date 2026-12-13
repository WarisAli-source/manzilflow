package com.manzilflow.customer.event;

public record SensitiveSmsRequestedEvent(String eventType, String phoneNumber, String message) {}
