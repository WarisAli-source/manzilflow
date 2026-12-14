package com.manzilflow.customer.controller;

import com.manzilflow.customer.dto.request.UpdateCustomerReturnStatusRequest;
import java.util.List;

import com.manzilflow.customer.dto.request.UpdateCustomerReturnRequest;
import com.manzilflow.customer.dto.request.AssignCustomerReturnRequest;
import com.manzilflow.customer.dto.response.CustomerReturnLocationResponse;
import com.manzilflow.customer.dto.response.CustomerReturnResponse;
import com.manzilflow.customer.entity.CustomerReturnStatus;
import com.manzilflow.customer.service.CustomerReturnService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/returns")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
public class CustomerReturnController {
    private final CustomerReturnService returnService;

    public CustomerReturnController(CustomerReturnService returnService) {
        this.returnService = returnService;
    }

    @GetMapping
    public ResponseEntity<List<CustomerReturnResponse>> list(
            Authentication authentication,
            @RequestParam(required = false) CustomerReturnStatus status) {
        return ResponseEntity.ok(returnService.companyReturns(authentication, status));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<CustomerReturnResponse> update(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateCustomerReturnRequest request) {
        return ResponseEntity.ok(returnService.update(authentication, id, request));
    }

    @PatchMapping("/{id}/driver-status")
    @PreAuthorize("hasAuthority('PLATFORM_OPERATOR')")
    public ResponseEntity<CustomerReturnResponse> driverStep(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateCustomerReturnStatusRequest request) {
        return ResponseEntity.ok(
                returnService.updateDriverStatusOnBehalf(authentication, id, request));
    }

    @PostMapping("/{id}/assignment")
    public ResponseEntity<CustomerReturnResponse> assign(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody AssignCustomerReturnRequest request) {
        return ResponseEntity.ok(returnService.assign(authentication, id, request));
    }

    @GetMapping("/{id}/locations")
    public ResponseEntity<List<CustomerReturnLocationResponse>> locations(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(returnService.companyLocationHistory(authentication, id));
    }
}
