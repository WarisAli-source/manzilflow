package com.manzilflow.dashboard.controller;


import com.manzilflow.dashboard.dto.response.AdminDashboardResponse;
import com.manzilflow.dashboard.dto.response.DispatcherDashboardResponse;
import com.manzilflow.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<AdminDashboardResponse> admin(Authentication authentication) {
        return ResponseEntity.ok(dashboardService.admin(authentication));
    }

    @GetMapping("/dispatcher")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<DispatcherDashboardResponse> dispatcher(
            Authentication authentication) {
        return ResponseEntity.ok(dashboardService.dispatcher(authentication));
    }
}
