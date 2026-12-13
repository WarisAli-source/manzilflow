package com.manzilflow.vehicle.controller;


import com.manzilflow.vehicle.dto.request.VehicleRequest;
import com.manzilflow.vehicle.dto.response.VehicleResponse;
import com.manzilflow.vehicle.service.VehicleService;
import java.util.List;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/vehicles")
@SecurityRequirement(name = "bearerAuth")
public class VehicleController {

    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<VehicleResponse>> list(Authentication authentication) {
        return ResponseEntity.ok(vehicleService.list(authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<VehicleResponse> get(Authentication authentication,
                                                @PathVariable Long id) {
        return ResponseEntity.ok(vehicleService.get(authentication, id));
    }

    @PostMapping
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<VehicleResponse> create(
            Authentication authentication,
            @Valid @RequestBody VehicleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(vehicleService.create(authentication, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<VehicleResponse> update(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody VehicleRequest request) {
        return ResponseEntity.ok(vehicleService.update(authentication, id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<Void> deactivate(Authentication authentication,
                                           @PathVariable Long id) {
        vehicleService.deactivate(authentication, id);
        return ResponseEntity.noContent().build();
    }
}
