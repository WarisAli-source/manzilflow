package com.manzilflow.shipment.controller;


import com.manzilflow.shipment.dto.response.ShipmentTrackingResponse;
import com.manzilflow.shipment.dto.request.DriverLocationRequest;
import com.manzilflow.shipment.dto.response.DriverLocationResponse;
import com.manzilflow.shipment.service.ShipmentService;
import com.manzilflow.shipment.service.TrackingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tracking")
public class TrackingController {

    private final ShipmentService shipmentService;
    private final TrackingService trackingService;

    public TrackingController(ShipmentService shipmentService, TrackingService trackingService) {
        this.shipmentService = shipmentService;
        this.trackingService = trackingService;
    }

    @GetMapping("/{shipmentNumber}")
    public ResponseEntity<ShipmentTrackingResponse> track(
            @PathVariable String shipmentNumber,
            @RequestParam(required = false) String token) {
        return ResponseEntity.ok(shipmentService.track(shipmentNumber, token));
    }

    @GetMapping("/{shipmentNumber}/locations")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<java.util.List<DriverLocationResponse>> locationHistory(
            Authentication authentication,
            @PathVariable String shipmentNumber) {
        return ResponseEntity.ok(trackingService.history(authentication, shipmentNumber));
    }

    @PostMapping("/locations")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<DriverLocationResponse> updateLocation(
            Authentication authentication,
            @Valid @RequestBody DriverLocationRequest request) {
        return ResponseEntity.ok(trackingService.update(authentication, request));
    }
}
