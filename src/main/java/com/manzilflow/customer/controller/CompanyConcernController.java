package com.manzilflow.customer.controller;

import java.util.List;

import com.manzilflow.customer.dto.request.UpdateConcernRequest;
import com.manzilflow.customer.dto.response.ConcernResponse;
import com.manzilflow.customer.entity.ConcernStatus;
import com.manzilflow.customer.service.CustomerConcernService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/concerns")
public class CompanyConcernController {
    private final CustomerConcernService concernService;

    public CompanyConcernController(CustomerConcernService concernService) {
        this.concernService = concernService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<ConcernResponse>> queue(
            Authentication authentication,
            @RequestParam(required = false) ConcernStatus status) {
        return ResponseEntity.ok(concernService.companyQueue(authentication, status));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<ConcernResponse> update(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateConcernRequest request) {
        return ResponseEntity.ok(concernService.update(authentication, id, request));
    }
}
