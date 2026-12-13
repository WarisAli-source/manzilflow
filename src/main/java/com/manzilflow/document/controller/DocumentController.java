package com.manzilflow.document.controller;


import com.manzilflow.document.dto.response.DocumentResponse;
import com.manzilflow.document.dto.request.ProofOfDeliveryRequest;
import com.manzilflow.document.dto.response.ProofOfDeliveryResponse;
import com.manzilflow.document.entity.DocumentType;
import com.manzilflow.document.service.DocumentService;
import com.manzilflow.document.service.ProofOfDeliveryService;
import java.nio.charset.StandardCharsets;
import java.util.List;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@SecurityRequirement(name = "bearerAuth")
public class DocumentController {

    private final DocumentService documentService;
    private final ProofOfDeliveryService proofOfDeliveryService;

    public DocumentController(DocumentService documentService,
                              ProofOfDeliveryService proofOfDeliveryService) {
        this.documentService = documentService;
        this.proofOfDeliveryService = proofOfDeliveryService;
    }

    @PostMapping(value = "/api/v1/shipments/{shipmentId}/documents",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<DocumentResponse> upload(
            Authentication authentication,
            @PathVariable Long shipmentId,
            @RequestParam("documentType") DocumentType documentType,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(documentService.upload(authentication, shipmentId, documentType, file));
    }

    @GetMapping("/api/v1/shipments/{shipmentId}/documents")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<List<DocumentResponse>> list(
            Authentication authentication,
            @PathVariable Long shipmentId) {
        return ResponseEntity.ok(documentService.list(authentication, shipmentId));
    }

    @GetMapping("/api/v1/documents/{documentId}/download")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<Resource> download(
            Authentication authentication,
            @PathVariable Long documentId) {
        DocumentService.DownloadDocument document =
                documentService.download(authentication, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.contentType()))
                .contentLength(document.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(document.fileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(document.resource());
    }

    @DeleteMapping("/api/v1/documents/{documentId}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<Void> delete(
            Authentication authentication,
            @PathVariable Long documentId) {
        documentService.delete(authentication, documentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/shipments/{shipmentId}/proof-of-delivery")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<ProofOfDeliveryResponse> createProofOfDelivery(
            Authentication authentication,
            @PathVariable Long shipmentId,
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody
            ProofOfDeliveryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                proofOfDeliveryService.create(authentication, shipmentId, request));
    }

    @GetMapping("/api/v1/shipments/{shipmentId}/proof-of-delivery")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<ProofOfDeliveryResponse> getProofOfDelivery(
            Authentication authentication,
            @PathVariable Long shipmentId) {
        return ResponseEntity.ok(proofOfDeliveryService.get(authentication, shipmentId));
    }
}
