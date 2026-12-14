package com.manzilflow.platform.service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The fixed phone numbers allowed to sign in as the platform owner. */
@Component
public class PlatformAccess {

    public static final String PRINCIPAL_PREFIX = "platform:";
    public static final String SUPER_ADMIN_ROLE = "ROLE_SUPER_ADMIN";
    /** Granted to company-scoped sessions opened by the platform owner. */
    public static final String OPERATOR_AUTHORITY = "PLATFORM_OPERATOR";
    public static final String OPERATOR_CLAIM = "platformPhone";

    private final Set<String> phoneNumbers;

    public PlatformAccess(@Value("${app.platform.admin-phones:}") String phoneNumbers) {
        this.phoneNumbers = Arrays.stream(phoneNumbers.split(","))
                .map(String::trim)
                .filter(phone -> !phone.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAllowed(String phoneNumber) {
        return phoneNumber != null && phoneNumbers.contains(phoneNumber);
    }
}
