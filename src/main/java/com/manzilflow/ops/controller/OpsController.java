package com.manzilflow.ops.controller;

import java.util.List;

import com.manzilflow.ops.dto.OpsDtos.*;
import com.manzilflow.ops.service.OpsService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class OpsController {

    private static final String STAFF = "hasAnyRole('COMPANY_ADMIN','DISPATCHER')";

    private final OpsService service;

    public OpsController(OpsService service) {
        this.service = service;
    }

    // NDR

    @PostMapping("/shipments/{id}/failed-attempt")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<AttemptResponse> failedAttempt(Authentication auth, @PathVariable Long id,
                                                         @Valid @RequestBody FailedAttemptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.reportFailedAttempt(auth, id, request));
    }

    @GetMapping("/ndr")
    @PreAuthorize(STAFF)
    public List<AttemptResponse> openAttempts(Authentication auth) {
        return service.openAttempts(auth);
    }

    @PostMapping("/ndr/{id}/resolve")
    @PreAuthorize(STAFF)
    public AttemptResponse resolve(Authentication auth, @PathVariable Long id,
                                   @Valid @RequestBody ResolveRequest request) {
        return service.resolve(auth, id, request);
    }

    // COD

    @PutMapping("/cod/shipments/{id}")
    @PreAuthorize(STAFF)
    public CodResponse setCod(Authentication auth, @PathVariable Long id,
                              @Valid @RequestBody CodRequest request) {
        return service.setCod(auth, id, request.amount());
    }

    @PostMapping("/cod/shipments/{id}/collect")
    @PreAuthorize("hasRole('DRIVER')")
    public CodResponse collect(Authentication auth, @PathVariable Long id) {
        return service.collect(auth, id);
    }

    @GetMapping("/cod")
    @PreAuthorize(STAFF)
    public List<CodResponse> codList(Authentication auth) {
        return service.codList(auth);
    }

    @GetMapping("/cod/mine")
    @PreAuthorize("hasRole('DRIVER')")
    public List<CodResponse> mine(Authentication auth) {
        return service.myCashInHand(auth);
    }

    @PostMapping("/cod/{id}/handover")
    @PreAuthorize(STAFF)
    public CodResponse handOver(Authentication auth, @PathVariable Long id) {
        return service.handOver(auth, id);
    }

    @PostMapping("/cod/{id}/remit")
    @PreAuthorize(STAFF)
    public CodResponse remit(Authentication auth, @PathVariable Long id,
                             @Valid @RequestBody RemitRequest request) {
        return service.remit(auth, id, request.reference());
    }

    // rate cards

    @GetMapping("/rate-cards")
    @PreAuthorize(STAFF)
    public List<RateCardResponse> rateCards(Authentication auth) {
        return service.rateCards(auth);
    }

    @PostMapping("/rate-cards")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<RateCardResponse> createRateCard(Authentication auth,
                                                           @Valid @RequestBody RateCardRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.saveRateCard(auth, null, request));
    }

    @PutMapping("/rate-cards/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public RateCardResponse updateRateCard(Authentication auth, @PathVariable Long id,
                                           @Valid @RequestBody RateCardRequest request) {
        return service.saveRateCard(auth, id, request);
    }

    @DeleteMapping("/rate-cards/{id}")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<Void> deleteRateCard(Authentication auth, @PathVariable Long id) {
        service.deleteRateCard(auth, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/rate-cards/quote")
    @PreAuthorize(STAFF)
    public QuoteResponse quote(Authentication auth, @Valid @RequestBody QuoteRequest request) {
        return service.quote(auth, request);
    }
}
