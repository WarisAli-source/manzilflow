package com.manzilflow.shipment.service;

import java.time.Instant;
import java.util.List;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.shipment.dto.request.CreateInboundReceiptRequest;
import com.manzilflow.shipment.dto.response.InboundReceiptResponse;
import com.manzilflow.shipment.entity.InboundReceipt;
import com.manzilflow.shipment.repository.InboundReceiptRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InboundReceiptService {
    private final InboundReceiptRepository receiptRepository;
    private final UserRepository userRepository;
    private final InAppNotificationService notificationService;

    public InboundReceiptService(InboundReceiptRepository receiptRepository,
                                 UserRepository userRepository,
                                 InAppNotificationService notificationService) {
        this.receiptRepository = receiptRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<InboundReceiptResponse> list(Authentication authentication) {
        User user = adminUser(authentication);
        return receiptRepository.findAllByCompanyOrderByReceivedAtDesc(user.getCompany())
                .stream().map(InboundReceiptResponse::from).toList();
    }

    @Transactional
    public InboundReceiptResponse receive(Authentication authentication,
                                          CreateInboundReceiptRequest request) {
        User user = adminUser(authentication);
        InboundReceipt receipt = new InboundReceipt();
        receipt.setCompany(user.getCompany());
        receipt.setReceivedBy(user);
        receipt.setSenderName(request.senderName().trim());
        receipt.setSenderPhone(trimToNull(request.senderPhone()));
        receipt.setTrackingNumber(trimToNull(request.trackingNumber()));
        receipt.setDescription(request.description().trim());
        receipt.setItemCondition(request.itemCondition());
        receipt.setNotes(trimToNull(request.notes()));
        receipt.setReceivedAt(Instant.now());
        receipt = receiptRepository.save(receipt);
        String tracking = receipt.getTrackingNumber() == null
                ? "receipt " + receipt.getId()
                : "tracking number " + receipt.getTrackingNumber();
        notificationService.notifyCompanyStaff(user.getCompany(),
                "Inbound shipment received",
                "An inbound shipment from " + receipt.getSenderName()
                        + " was recorded with " + tracking + ".",
                "INBOUND_RECEIPT", receipt.getId());
        return InboundReceiptResponse.from(receipt);
    }

    private User adminUser(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() != Role.COMPANY_ADMIN) {
            throw new AccessDeniedException("Only administrators can receive inbound shipments");
        }
        return user;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
