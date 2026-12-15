package com.manzilflow.platform.controller;

import java.util.List;

import com.manzilflow.auth.dto.request.RegisterCompanyRequest;
import com.manzilflow.auth.dto.response.AuthResponse;
import com.manzilflow.company.dto.request.UpdateCompanyRequest;
import com.manzilflow.platform.dto.PlatformDtos;
import com.manzilflow.platform.dto.PlatformDtos.CompanyDetail;
import com.manzilflow.platform.dto.PlatformDtos.CompanySummary;
import com.manzilflow.platform.dto.PlatformDtos.StatusRequest;
import com.manzilflow.platform.service.PlatformCompanyService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/companies")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformCompanyController {

    private final PlatformCompanyService companyService;

    public PlatformCompanyController(PlatformCompanyService companyService) {
        this.companyService = companyService;
    }

    @GetMapping
    public List<CompanySummary> list() {
        return companyService.list();
    }

    @PostMapping
    public ResponseEntity<CompanySummary> create(
            @Valid @RequestBody RegisterCompanyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(companyService.create(request));
    }

    @PutMapping("/{id}/users/{userId}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable Long id, @PathVariable Long userId,
                                              @RequestBody java.util.Map<String, String> body) {
        String password = body.get("password");
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters");
        }
        companyService.resetPassword(id, userId, password);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/overview")
    public PlatformDtos.PlatformOverview overview() {
        return companyService.overview();
    }

    @PutMapping("/{id}/plan")
    public CompanySummary plan(@PathVariable Long id,
                               @Valid @RequestBody PlatformDtos.PlanRequest request) {
        return companyService.setPlan(id, request);
    }

    @GetMapping("/{id}")
    public CompanyDetail detail(@PathVariable Long id) {
        return companyService.detail(id);
    }

    @PutMapping("/{id}")
    public CompanySummary update(@PathVariable Long id,
                                 @Valid @RequestBody UpdateCompanyRequest request) {
        return companyService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public CompanySummary status(@PathVariable Long id,
                                 @Valid @RequestBody StatusRequest request) {
        return companyService.setCompanyActive(id, request.active());
    }

    @PatchMapping("/{id}/users/{userId}/status")
    public ResponseEntity<Void> userStatus(@PathVariable Long id, @PathVariable Long userId,
                                           @Valid @RequestBody StatusRequest request) {
        companyService.setUserActive(id, userId, request.active());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/drivers/{driverId}/status")
    public ResponseEntity<Void> driverStatus(@PathVariable Long id, @PathVariable Long driverId,
                                             @Valid @RequestBody StatusRequest request) {
        companyService.setDriverActive(id, driverId, request.active());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/vehicles/{vehicleId}/status")
    public ResponseEntity<Void> vehicleStatus(@PathVariable Long id, @PathVariable Long vehicleId,
                                              @Valid @RequestBody StatusRequest request) {
        companyService.setVehicleActive(id, vehicleId, request.active());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/session")
    public AuthResponse openSession(Authentication authentication, @PathVariable Long id) {
        return companyService.openSession(id, authentication.getName());
    }
}
