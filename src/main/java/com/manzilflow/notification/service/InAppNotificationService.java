package com.manzilflow.notification.service;

import java.time.Instant;
import java.util.List;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.company.entity.Company;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.notification.dto.InAppNotificationResponse;
import com.manzilflow.notification.entity.InAppNotification;
import com.manzilflow.notification.repository.InAppNotificationRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InAppNotificationService {
    private final InAppNotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;

    public InAppNotificationService(InAppNotificationRepository notificationRepository,
                                    UserRepository userRepository,
                                    CustomerRepository customerRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
    }

    @Transactional(readOnly = true)
    public List<InAppNotificationResponse> list(Authentication authentication) {
        if (isCustomer(authentication)) {
            Customer customer = customer(authentication);
            return notificationRepository.findTop50ByRecipientCustomer_IdOrderByCreatedAtDesc(
                            customer.getId()).stream()
                    .map(InAppNotificationResponse::from)
                    .toList();
        }
        User user = user(authentication);
        return notificationRepository.findTop50ByRecipientUser_IdOrderByCreatedAtDesc(
                        user.getId()).stream()
                .map(InAppNotificationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(Authentication authentication) {
        if (isCustomer(authentication)) {
            return notificationRepository.countByRecipientCustomer_IdAndReadAtIsNull(
                    customer(authentication).getId());
        }
        return notificationRepository.countByRecipientUser_IdAndReadAtIsNull(
                user(authentication).getId());
    }

    @Transactional
    public InAppNotificationResponse markRead(Authentication authentication, Long id) {
        InAppNotification notification = findForRecipient(authentication, id);
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return InAppNotificationResponse.from(notification);
    }

    @Transactional
    public long markAllRead(Authentication authentication) {
        List<InAppNotification> unread;
        if (isCustomer(authentication)) {
            unread = notificationRepository.findAllByRecipientCustomer_IdAndReadAtIsNull(
                    customer(authentication).getId());
        } else {
            unread = notificationRepository.findAllByRecipientUser_IdAndReadAtIsNull(
                    user(authentication).getId());
        }
        Instant now = Instant.now();
        unread.forEach(notification -> notification.setReadAt(now));
        notificationRepository.saveAll(unread);
        return unread.size();
    }

    @Transactional
    public void notifyCompanyStaff(Company company, String title, String message,
                                   String relatedType, Long relatedId) {
        List<User> recipients = userRepository.findAllByCompanyAndRoleInAndEnabledTrue(
                company, List.of(Role.COMPANY_ADMIN, Role.DISPATCHER));
        recipients.forEach(user -> save(user, null, title, message, relatedType, relatedId));
    }

    @Transactional
    public void notifyUser(User user, String title, String message,
                           String relatedType, Long relatedId) {
        if (user != null && user.isEnabled()) {
            save(user, null, title, message, relatedType, relatedId);
        }
    }

    @Transactional
    public void notifyCustomer(Customer customer, String title, String message,
                               String relatedType, Long relatedId) {
        if (customer != null && customer.isActive()) {
            save(null, customer, title, message, relatedType, relatedId);
        }
    }

    @Transactional
    public void notifyCustomerByContact(String email, String phone, String title,
                                        String message, String relatedType, Long relatedId) {
        Customer customer = phone == null || phone.isBlank()
                ? null : customerRepository.findByPhoneNumber(phone).orElse(null);
        if (customer == null && email != null && !email.isBlank()) {
            customer = customerRepository.findByEmailIgnoreCase(email).orElse(null);
        }
        notifyCustomer(customer, title, message, relatedType, relatedId);
    }

    private InAppNotification findForRecipient(Authentication authentication, Long id) {
        if (isCustomer(authentication)) {
            return notificationRepository.findByIdAndRecipientCustomer_Id(
                            id, customer(authentication).getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Notification not found"));
        }
        return notificationRepository.findByIdAndRecipientUser_Id(id, user(authentication).getId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
    }

    private User user(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Customer customer(Authentication authentication) {
        return customerRepository.findByPhoneNumber(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    private boolean isCustomer(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_CUSTOMER".equals(authority.getAuthority()));
    }

    private void save(User user, Customer customer, String title, String message,
                      String relatedType, Long relatedId) {
        InAppNotification notification = new InAppNotification();
        notification.setRecipientUser(user);
        notification.setRecipientCustomer(customer);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setRelatedType(relatedType);
        notification.setRelatedId(relatedId);
        notification.setCreatedAt(Instant.now());
        notificationRepository.save(notification);
    }
}
