package com.manzilflow.ondemand.controller;

import java.math.BigDecimal;
import java.util.Map;

import com.manzilflow.ondemand.service.GoTestToolsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/go/test-tools")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class GoTestToolsController {

    public record PinRequest(@NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
                             @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {}

    private final GoTestToolsService tools;

    public GoTestToolsController(GoTestToolsService tools) {
        this.tools = tools;
    }

    @GetMapping
    public Map<String, Boolean> status() {
        return Map.of("enabled", tools.enabled());
    }

    @GetMapping("/drivers/{id}")
    public GoTestToolsService.DriverState state(@PathVariable Long id) {
        return tools.state(id);
    }

    @PostMapping("/drivers/{id}/location")
    public ResponseEntity<Void> pin(@PathVariable Long id, @Valid @RequestBody PinRequest request) {
        tools.pinLocation(id, request.latitude(), request.longitude());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/drivers/{id}/location/release")
    public ResponseEntity<Void> release(@PathVariable Long id) {
        tools.releaseLocation(id);
        return ResponseEntity.noContent().build();
    }
}
