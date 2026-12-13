package com.manzilflow.customer.controller;

import java.util.List;

import com.manzilflow.customer.dto.request.CustomerReturnLocationRequest;
import com.manzilflow.customer.dto.request.UpdateCustomerReturnStatusRequest;
import com.manzilflow.customer.dto.response.CustomerReturnLocationResponse;
import com.manzilflow.customer.dto.response.CustomerReturnResponse;
import com.manzilflow.customer.service.CustomerReturnService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/driver/returns")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('DRIVER')")
public class DriverCustomerReturnController {
    private final CustomerReturnService returnService;

    public DriverCustomerReturnController(CustomerReturnService returnService) {
        this.returnService = returnService;
    }

    @GetMapping
    public ResponseEntity<List<CustomerReturnResponse>> assignedReturns(
            Authentication authentication) {
        return ResponseEntity.ok(returnService.driverReturns(authentication));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<CustomerReturnResponse> updateStatus(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateCustomerReturnStatusRequest request) {
        return ResponseEntity.ok(
                returnService.updateDriverStatus(authentication, id, request));
    }

    @PostMapping("/{id}/locations")
    public ResponseEntity<CustomerReturnLocationResponse> updateLocation(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody CustomerReturnLocationRequest request) {
        return ResponseEntity.ok(
                returnService.updateDriverLocation(authentication, id, request));
    }
}
