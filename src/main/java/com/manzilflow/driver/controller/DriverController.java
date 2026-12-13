package com.manzilflow.driver.controller;


import com.manzilflow.driver.dto.request.DriverRequest;
import com.manzilflow.driver.dto.response.DriverResponse;
import com.manzilflow.driver.service.DriverService;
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
@RequestMapping("/api/v1/drivers")
@SecurityRequirement(name = "bearerAuth")
public class DriverController {

    private final DriverService driverService;

    public DriverController(DriverService driverService) {
        this.driverService = driverService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<DriverResponse>> list(Authentication authentication) {
        return ResponseEntity.ok(driverService.list(authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<DriverResponse> get(Authentication authentication,
                                              @PathVariable Long id) {
        return ResponseEntity.ok(driverService.get(authentication, id));
    }

    @PostMapping
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<DriverResponse> create(
            Authentication authentication,
            @Valid @RequestBody DriverRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(driverService.create(authentication, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<DriverResponse> update(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody DriverRequest request) {
        return ResponseEntity.ok(driverService.update(authentication, id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<Void> deactivate(Authentication authentication,
                                           @PathVariable Long id) {
        driverService.deactivate(authentication, id);
        return ResponseEntity.noContent().build();
    }
}
