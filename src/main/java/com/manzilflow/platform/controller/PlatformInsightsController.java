package com.manzilflow.platform.controller;

import java.math.BigDecimal;
import java.util.List;

import com.manzilflow.platform.service.PlatformInsightsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import com.manzilflow.platform.service.PlatformInsightsService.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class PlatformInsightsController {

    public record PaymentBody(BigDecimal amount, int months, String method, String reference) {}
    public record AnnouncementBody(String message, String severity, Integer days) {}
    public record ActiveBody(@NotNull Boolean active) {}

    private final PlatformInsightsService service;

    public PlatformInsightsController(PlatformInsightsService service) {
        this.service = service;
    }

    @GetMapping("/platform/analytics")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Analytics analytics() {
        return service.analytics();
    }

    @GetMapping("/platform/audit")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<AuditView> audit(@RequestParam(required = false) Long companyId) {
        return service.auditLog(companyId);
    }

    @GetMapping("/platform/payments")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<PaymentView> payments() {
        return service.payments();
    }

    @PostMapping("/platform/companies/{id}/payments")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PaymentView pay(@PathVariable Long id, @RequestBody PaymentBody body) {
        return service.recordPayment(id, body.amount(), body.months(), body.method(),
                body.reference());
    }

    @GetMapping("/platform/announcements")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<AnnouncementView> announcements() {
        return service.allAnnouncements();
    }

    @PostMapping("/platform/announcements")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AnnouncementView announce(@RequestBody AnnouncementBody body) {
        return service.announce(body.message(), body.severity(), body.days());
    }

    @PatchMapping("/platform/announcements/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AnnouncementView toggle(@PathVariable Long id, @Valid @RequestBody ActiveBody body) {
        return service.setAnnouncementActive(id, body.active());
    }

    /** Shown as a banner to every signed-in company user and customer. */
    @GetMapping("/announcements/active")
    public List<AnnouncementView> active() {
        return service.activeAnnouncements();
    }
}
