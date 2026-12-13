package com.manzilflow.customer.service;

public class InvalidDeliveryOtpException extends RuntimeException {
    public InvalidDeliveryOtpException(String message) {
        super(message);
    }
}
