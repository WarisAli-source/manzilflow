package com.manzilflow.notification.controller;

import java.util.List;

import com.manzilflow.notification.dto.InAppNotificationResponse;
import com.manzilflow.notification.service.InAppNotificationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER','CUSTOMER')")
public class InAppNotificationController {
    private final InAppNotificationService notificationService;

    public InAppNotificationController(InAppNotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<List<InAppNotificationResponse>> list(
            Authentication authentication) {
        return ResponseEntity.ok(notificationService.list(authentication));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> unreadCount(Authentication authentication) {
        return ResponseEntity.ok(
                new UnreadCountResponse(notificationService.unreadCount(authentication)));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<InAppNotificationResponse> markRead(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(notificationService.markRead(authentication, id));
    }

    @PostMapping("/read-all")
    public ResponseEntity<ReadAllResponse> markAllRead(Authentication authentication) {
        return ResponseEntity.ok(
                new ReadAllResponse(notificationService.markAllRead(authentication)));
    }

    public record UnreadCountResponse(long unreadCount) {}

    public record ReadAllResponse(long updatedCount) {}
}
