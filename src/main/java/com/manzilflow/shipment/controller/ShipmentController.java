package com.manzilflow.shipment.controller;


import com.manzilflow.shipment.dto.request.AssignShipmentRequest;
import com.manzilflow.shipment.dto.request.CreateShipmentRequest;
import com.manzilflow.shipment.dto.request.UpdateShipmentStatusRequest;
import com.manzilflow.shipment.dto.request.DeliveryExceptionRequest;
import com.manzilflow.shipment.dto.request.UpdateShipmentCustomerContactRequest;
import com.manzilflow.customer.service.CustomerAccountService;
import com.manzilflow.customer.dto.response.CustomerShipmentInvitationEventResponse;
import com.manzilflow.customer.dto.response.ShipmentInvitationIssueResponse;
import com.manzilflow.shipment.dto.response.ShipmentResponse;
import com.manzilflow.shipment.dto.response.ShipmentAssignmentHistoryResponse;
import com.manzilflow.shipment.service.ShipmentService;
import java.util.List;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import com.manzilflow.shipment.entity.ShipmentStatus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipments")
@SecurityRequirement(name = "bearerAuth")
public class ShipmentController {

    private final ShipmentService shipmentService;
    private final CustomerAccountService customerAccountService;

    public ShipmentController(ShipmentService shipmentService,
                              CustomerAccountService customerAccountService) {
        this.shipmentService = shipmentService;
        this.customerAccountService = customerAccountService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<Page<ShipmentResponse>> list(
            Authentication authentication,
            @RequestParam(required = false) ShipmentStatus status,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) Long driverId,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {
        return ResponseEntity.ok(shipmentService.list(authentication, status, fromDate, toDate,
                driverId, vehicleId, page, size, sortBy, direction));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<ShipmentResponse> get(Authentication authentication,
                                                 @PathVariable Long id) {
        return ResponseEntity.ok(shipmentService.get(authentication, id));
    }

    @GetMapping("/{id}/assignment-history")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<List<ShipmentAssignmentHistoryResponse>> assignmentHistory(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(shipmentService.assignmentHistory(authentication, id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<ShipmentResponse> create(
            Authentication authentication,
            @Valid @RequestBody CreateShipmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(shipmentService.create(authentication, request));
    }

    @PostMapping("/{id}/assignment")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<ShipmentResponse> assign(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody AssignShipmentRequest request) {
        return ResponseEntity.ok(shipmentService.assign(authentication, id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<ShipmentResponse> updateStatus(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateShipmentStatusRequest request) {
        return ResponseEntity.ok(shipmentService.updateStatus(authentication, id, request));
    }

    @PatchMapping("/{id}/customer-contact")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<Void> updateCustomerContact(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateShipmentCustomerContactRequest request) {
        customerAccountService.updateShipmentReceiverPhone(
                authentication, id, request.customerPhone());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/customer-invitation")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<ShipmentInvitationIssueResponse> inviteCustomer(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                customerAccountService.issueShipmentInvitation(authentication, id));
    }

    @GetMapping("/{id}/customer-invitation/logs")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
    public ResponseEntity<List<CustomerShipmentInvitationEventResponse>> invitationLogs(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(
                customerAccountService.shipmentInvitationEvents(authentication, id));
    }

    @PostMapping("/{id}/delivery-exceptions")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<ShipmentResponse> deliveryException(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody DeliveryExceptionRequest request) {
        return ResponseEntity.ok(
                shipmentService.deliverByAdminException(authentication, id, request));
    }

}
