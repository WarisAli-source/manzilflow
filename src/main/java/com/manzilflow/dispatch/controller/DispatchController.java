package com.manzilflow.dispatch.controller;

import com.manzilflow.dispatch.dto.response.DispatchAvailabilityResponse;
import com.manzilflow.dispatch.dto.response.DispatchMapResponse;
import com.manzilflow.dispatch.service.DispatchService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dispatch")
@SecurityRequirement(name = "bearerAuth")
public class DispatchController {

    private final DispatchService dispatchService;

    public DispatchController(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping("/availability")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<DispatchAvailabilityResponse> availability(
            Authentication authentication) {
        return ResponseEntity.ok(dispatchService.availability(authentication));
    }

    @GetMapping("/map")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<DispatchMapResponse> map(Authentication authentication) {
        return ResponseEntity.ok(dispatchService.map(authentication));
    }
}
