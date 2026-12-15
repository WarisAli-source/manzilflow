package com.manzilflow.notification.service;

import java.util.Optional;

import com.manzilflow.common.util.PhoneNumbers;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds the email address on file for a phone number, so sign-in codes can go by email. */
@Service
public class OtpEmailResolver {

    private final CustomerRepository customerRepository;
    private final DriverRepository driverRepository;
    private final UserRepository userRepository;
    private final String platformAdminEmail;

    public OtpEmailResolver(CustomerRepository customerRepository,
                            DriverRepository driverRepository,
                            UserRepository userRepository,
                            @Value("${app.platform.admin-email:}") String platformAdminEmail) {
        this.customerRepository = customerRepository;
        this.driverRepository = driverRepository;
        this.userRepository = userRepository;
        this.platformAdminEmail = platformAdminEmail == null ? "" : platformAdminEmail.trim();
    }

    @Transactional(readOnly = true)
    public Optional<String> emailFor(String eventType, String phoneNumber) {
        if (eventType != null && eventType.startsWith("platform-")) {
            return platformAdminEmail.isBlank() ? Optional.empty() : Optional.of(platformAdminEmail);
        }
        String digits = PhoneNumbers.digits(phoneNumber);
        if (digits.length() < 10) {
            return Optional.empty();
        }
        if ("driver-login".equals(eventType)) {
            var drivers = driverRepository
                    .findAllByPhoneSuffix(digits.substring(digits.length() - 4)).stream()
                    .filter(d -> PhoneNumbers.digits(d.getPhoneNumber()).equals(digits))
                    .toList();
            if (drivers.size() == 1) {
                return userRepository.findByDriver(drivers.getFirst())
                        .map(u -> u.getEmail()).filter(e -> e != null && !e.isBlank());
            }
            return Optional.empty();
        }
        return customerRepository.findByPhoneNumber(phoneNumber)
                .or(() -> customerRepository.findByPhoneNumber("+" + digits))
                .map(c -> c.getEmail()).filter(e -> e != null && !e.isBlank());
    }
}
