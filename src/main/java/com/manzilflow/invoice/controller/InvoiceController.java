package com.manzilflow.invoice.controller;


import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.manzilflow.invoice.dto.request.CreateInvoiceRequest;
import com.manzilflow.invoice.dto.request.RecordPaymentRequest;
import com.manzilflow.invoice.dto.request.UpdatePaymentStatusRequest;
import com.manzilflow.invoice.dto.response.InvoiceResponse;
import com.manzilflow.invoice.dto.response.PaymentReceiptResponse;
import com.manzilflow.invoice.dto.response.InvoiceAuditHistoryResponse;
import com.manzilflow.invoice.service.InvoiceService;
import java.util.List;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/v1/invoices")
@SecurityRequirement(name = "bearerAuth")
public class InvoiceController {

    private final InvoiceService invoiceService;

    public InvoiceController(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<InvoiceResponse>> list(Authentication authentication) {
        return ResponseEntity.ok(invoiceService.list(authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<InvoiceResponse> get(Authentication authentication,
                                                @PathVariable Long id) {
        return ResponseEntity.ok(invoiceService.get(authentication, id));
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<byte[]> pdf(Authentication authentication, @PathVariable Long id) {
        InvoiceService.InvoicePdf pdf = invoiceService.pdf(authentication, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + pdf.fileName() + "\"")
                .body(pdf.content());
    }

    @PostMapping
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<InvoiceResponse> create(
            Authentication authentication,
            @Valid @RequestBody CreateInvoiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invoiceService.create(authentication, request));
    }

    @PatchMapping("/{id}/payment-status")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<InvoiceResponse> updatePaymentStatus(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePaymentStatusRequest request) {
        return ResponseEntity.ok(invoiceService.updatePaymentStatus(
                authentication, id, request));
    }

    @PostMapping("/{id}/payments")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<PaymentReceiptResponse> recordPayment(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody RecordPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                invoiceService.recordPayment(authentication, id, request));
    }

    @GetMapping("/{id}/payments")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<PaymentReceiptResponse>> payments(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(invoiceService.payments(authentication, id));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<InvoiceAuditHistoryResponse>> auditHistory(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(invoiceService.auditHistory(authentication, id));
    }
}
