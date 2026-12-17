package com.manzilflow.ondemand.controller;

import com.manzilflow.ondemand.dto.GoDriverDtos.*;
import com.manzilflow.ondemand.entity.GoDriverDocument;
import com.manzilflow.ondemand.service.GoDriverApplicationService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class GoDriverApplicationController {

    private static final String TOKEN = "X-Application-Token";
    private final GoDriverApplicationService service;

    public GoDriverApplicationController(GoDriverApplicationService service) {
        this.service = service;
    }

    // applicant (public, identified by the application token)

    @PostMapping("/go/driver-apply/register")
    public ResponseEntity<Session> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.register(request));
    }

    @PostMapping("/go/driver-apply/login")
    public Session login(@Valid @RequestBody LoginRequest request) {
        return service.login(request);
    }

    @GetMapping("/go/driver-apply/me")
    public ApplicationDetail me(@RequestHeader(value = TOKEN, required = false) String token) {
        return service.me(token);
    }

    @PutMapping("/go/driver-apply/me")
    public ApplicationDetail update(@RequestHeader(value = TOKEN, required = false) String token, @Valid @RequestBody DetailsRequest request) {
        return service.update(token, request);
    }

    @PostMapping(value = "/go/driver-apply/me/documents/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApplicationDetail upload(@RequestHeader(value = TOKEN, required = false) String token, @PathVariable String type,
                                    @RequestPart("file") MultipartFile file) {
        return service.upload(token, type, file);
    }

    @PostMapping("/go/driver-apply/me/submit")
    public ApplicationDetail submit(@RequestHeader(value = TOKEN, required = false) String token) {
        return service.submit(token);
    }

    @GetMapping("/go/orders/{id}/driver-photo")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Resource> driverPhoto(Authentication authentication, @PathVariable Long id) {
        GoDriverDocument doc = service.driverPhoto(authentication, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(doc.getContentType()))
                .header("X-Content-Type-Options", "nosniff").body(service.documentFile(doc));
    }

    // super admin

    @GetMapping("/platform/go/driver-applications")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<ApplicationSummary> list(@RequestParam(required = false) String status) {
        return service.list(status);
    }

    @GetMapping("/platform/go/driver-applications/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail get(@PathVariable Long id) {
        return service.get(id);
    }

    @GetMapping("/platform/go/driver-applications/{id}/documents/{type}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Resource> document(@PathVariable Long id, @PathVariable String type) {
        GoDriverDocument doc = service.documentMeta(id, type);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.getContentType() == null ? "application/octet-stream" : doc.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .body(service.documentFile(doc));
    }

    @PostMapping("/platform/go/driver-applications/{id}/approve")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail approve(Authentication authentication, @PathVariable Long id) {
        return service.approve(authentication, id);
    }

    @PostMapping("/platform/go/driver-applications/{id}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail reject(Authentication authentication, @PathVariable Long id, @Valid @RequestBody NoteRequest request) {
        return service.reject(authentication, id, request.note());
    }

    @PostMapping("/platform/go/driver-applications/{id}/request-changes")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail changes(Authentication authentication, @PathVariable Long id, @Valid @RequestBody NoteRequest request) {
        return service.requestChanges(authentication, id, request.note());
    }

    @PostMapping("/platform/go/driver-applications/{id}/suspend")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail suspend(Authentication authentication, @PathVariable Long id) {
        return service.setSuspended(authentication, id, true);
    }

    @PostMapping("/platform/go/driver-applications/{id}/reactivate")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApplicationDetail reactivate(Authentication authentication, @PathVariable Long id) {
        return service.setSuspended(authentication, id, false);
    }
}
