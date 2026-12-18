package com.manzilflow.ondemand.controller;

import java.math.BigDecimal;

import com.manzilflow.ondemand.entity.GoOrderProof;
import com.manzilflow.ondemand.service.GoExtrasService;
import com.manzilflow.ondemand.service.GoExtrasService.Extras;
import com.manzilflow.ondemand.service.GoExtrasService.Stats;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class GoExtrasController {

    public record TipRequest(@NotNull BigDecimal amount) {}

    private final GoExtrasService service;
    private final com.manzilflow.ondemand.service.GoPromoService promos;

    public GoExtrasController(GoExtrasService service, com.manzilflow.ondemand.service.GoPromoService promos) {
        this.service = service;
        this.promos = promos;
    }

    @GetMapping("/go/promo/{code}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public com.manzilflow.ondemand.service.GoPromoService.PromoResponse checkPromo(@PathVariable String code) {
        return promos.check(code);
    }

    @GetMapping("/platform/go/promos")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public java.util.List<com.manzilflow.ondemand.service.GoPromoService.PromoResponse> listPromos() {
        return promos.list();
    }

    @PostMapping("/platform/go/promos")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public com.manzilflow.ondemand.service.GoPromoService.PromoResponse createPromo(
            @jakarta.validation.Valid @RequestBody com.manzilflow.ondemand.service.GoPromoService.PromoRequest request) {
        return promos.create(request);
    }

    @PostMapping("/platform/go/promos/{id}/active")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public com.manzilflow.ondemand.service.GoPromoService.PromoResponse setPromoActive(@PathVariable Long id, @RequestBody java.util.Map<String, Boolean> body) {
        return promos.setActive(id, Boolean.TRUE.equals(body.get("active")));
    }

    @GetMapping("/go/orders/{id}/extras")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Extras extras(Authentication authentication, @PathVariable Long id) {
        return service.extras(authentication, id);
    }

    @PostMapping("/go/orders/{id}/tip")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Extras tip(Authentication authentication, @PathVariable Long id, @RequestBody TipRequest request) {
        return service.tip(authentication, id, request.amount());
    }

    @GetMapping("/go/orders/{id}/proof")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<byte[]> proof(Authentication authentication, @PathVariable Long id) {
        GoOrderProof proof = service.proofForCustomer(authentication, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(proof.getContentType()))
                .header("X-Content-Type-Options", "nosniff").body(proof.getData());
    }

    @PostMapping(value = "/go/driver/jobs/{id}/proof", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<Void> uploadProof(Authentication authentication, @PathVariable Long id,
                                            @RequestPart("file") MultipartFile file) {
        service.uploadProof(authentication, id, file);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/platform/go/stats")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Stats stats() {
        return service.stats();
    }
}
