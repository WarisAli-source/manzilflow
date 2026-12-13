package com.manzilflow.customer.controller;

import java.nio.charset.StandardCharsets;

import com.manzilflow.customer.dto.response.ConcernAttachmentResponse;
import com.manzilflow.customer.service.CustomerConcernService;
import com.manzilflow.customer.service.CustomerConcernService.AttachmentDownload;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class ConcernAttachmentController {

    private final CustomerConcernService concernService;

    public ConcernAttachmentController(CustomerConcernService concernService) {
        this.concernService = concernService;
    }

    @PostMapping(value = "/customer/concerns/{id}/attachments",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ConcernAttachmentResponse> addByCustomer(
            Authentication authentication, @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(concernService.addCustomerAttachment(authentication, id, file));
    }

    @GetMapping("/customer/concerns/{id}/attachments/{attachmentId}/download")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Resource> downloadByCustomer(
            Authentication authentication, @PathVariable Long id,
            @PathVariable Long attachmentId) {
        return file(concernService.customerAttachment(authentication, id, attachmentId));
    }

    @PostMapping(value = "/concerns/{id}/attachments",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<ConcernAttachmentResponse> addByCompany(
            Authentication authentication, @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(concernService.addCompanyAttachment(authentication, id, file));
    }

    @GetMapping("/concerns/{id}/attachments/{attachmentId}/download")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<Resource> downloadByCompany(
            Authentication authentication, @PathVariable Long id,
            @PathVariable Long attachmentId) {
        return file(concernService.companyAttachment(authentication, id, attachmentId));
    }

    private ResponseEntity<Resource> file(AttachmentDownload download) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.fileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.resource());
    }
}
