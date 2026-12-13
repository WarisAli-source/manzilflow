package com.manzilflow.shipment.controller;

import java.util.List;

import com.manzilflow.shipment.dto.request.CreateInboundReceiptRequest;
import com.manzilflow.shipment.dto.response.InboundReceiptResponse;
import com.manzilflow.shipment.service.InboundReceiptService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inbound-receipts")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('COMPANY_ADMIN')")
public class InboundReceiptController {
    private final InboundReceiptService receiptService;

    public InboundReceiptController(InboundReceiptService receiptService) {
        this.receiptService = receiptService;
    }

    @GetMapping
    public ResponseEntity<List<InboundReceiptResponse>> list(
            Authentication authentication) {
        return ResponseEntity.ok(receiptService.list(authentication));
    }

    @PostMapping
    public ResponseEntity<InboundReceiptResponse> receive(
            Authentication authentication,
            @Valid @RequestBody CreateInboundReceiptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(receiptService.receive(authentication, request));
    }
}
