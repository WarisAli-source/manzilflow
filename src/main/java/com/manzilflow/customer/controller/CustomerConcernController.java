package com.manzilflow.customer.controller;

import java.util.List;

import com.manzilflow.customer.dto.request.CreateConcernRequest;
import com.manzilflow.customer.dto.response.ConcernResponse;
import com.manzilflow.customer.service.CustomerConcernService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customer")
public class CustomerConcernController {
    private final CustomerConcernService concernService;

    public CustomerConcernController(CustomerConcernService concernService) {
        this.concernService = concernService;
    }

    @PostMapping("/shipments/{id}/concerns")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ConcernResponse> create(
            Authentication authentication, @PathVariable Long id,
            @Valid @RequestBody CreateConcernRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(concernService.create(authentication, id, request));
    }

    @GetMapping("/concerns")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<ConcernResponse>> list(Authentication authentication) {
        return ResponseEntity.ok(concernService.customerConcerns(authentication));
    }

    @GetMapping("/concerns/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ConcernResponse> get(Authentication authentication,
                                                @PathVariable Long id) {
        return ResponseEntity.ok(concernService.customerConcern(authentication, id));
    }
}
