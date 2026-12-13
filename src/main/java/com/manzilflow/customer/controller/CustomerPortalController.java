package com.manzilflow.customer.controller;

import java.util.List;

import com.manzilflow.customer.dto.request.CustomerLoginRequest;
import com.manzilflow.customer.dto.request.CustomerPasswordResetRequest;
import com.manzilflow.customer.dto.request.CustomerPhoneCodeRequest;
import com.manzilflow.customer.dto.request.CustomerPhoneRequest;
import com.manzilflow.customer.dto.request.CustomerRegisterRequest;
import com.manzilflow.customer.dto.request.CreateCustomerReturnRequest;
import com.manzilflow.customer.dto.request.LinkShipmentRequest;
import com.manzilflow.customer.dto.response.CustomerAuthResponse;
import com.manzilflow.customer.dto.response.CustomerLoginChallengeResponse;
import com.manzilflow.customer.dto.response.CustomerReturnResponse;
import com.manzilflow.customer.dto.response.CustomerReturnLocationResponse;
import com.manzilflow.customer.dto.response.CustomerShipmentResponse;
import com.manzilflow.shipment.dto.response.ShipmentTrackingResponse;
import com.manzilflow.customer.dto.response.VerificationPendingResponse;
import com.manzilflow.customer.service.CustomerAccountService;
import com.manzilflow.customer.service.CustomerPortalService;
import com.manzilflow.customer.service.CustomerReturnService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1/customer")
public class CustomerPortalController {
    private final CustomerAccountService accountService;
    private final CustomerPortalService portalService;
    private final CustomerReturnService returnService;

    public CustomerPortalController(CustomerAccountService accountService,
                                    CustomerPortalService portalService,
                                    CustomerReturnService returnService) {
        this.accountService = accountService;
        this.portalService = portalService;
        this.returnService = returnService;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<VerificationPendingResponse> register(
            @Valid @RequestBody CustomerRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(accountService.register(request));
    }

    @PostMapping("/auth/verify-phone")
    public ResponseEntity<CustomerAuthResponse> verifyPhone(
            @Valid @RequestBody CustomerPhoneCodeRequest request) {
        return ResponseEntity.ok(accountService.verifyPhone(request));
    }

    @PostMapping("/auth/resend-verification")
    public ResponseEntity<Void> resendVerification(
            @Valid @RequestBody CustomerPhoneRequest request) {
        accountService.resendVerification(request);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/auth/login")
    public ResponseEntity<CustomerLoginChallengeResponse> login(
            @Valid @RequestBody CustomerLoginRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.accepted()
                .body(accountService.login(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/auth/verify-login")
    public ResponseEntity<CustomerAuthResponse> verifyLogin(
            @Valid @RequestBody CustomerPhoneCodeRequest request) {
        return ResponseEntity.ok(accountService.verifyLogin(request));
    }

    @PostMapping("/auth/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody CustomerPhoneRequest request) {
        accountService.requestPasswordReset(request);
        return ResponseEntity.accepted().body(
                new MessageResponse("If an active account exists, a reset code has been sent."));
    }

    @PostMapping("/auth/reset-password")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody CustomerPasswordResetRequest request) {
        accountService.resetPassword(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/shipments/link")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> linkShipment(Authentication authentication,
                                              @Valid @RequestBody LinkShipmentRequest request) {
        accountService.linkShipment(authentication, request.invitationToken());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/shipments")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<CustomerShipmentResponse>> shipments(
            Authentication authentication) {
        return ResponseEntity.ok(portalService.shipments(authentication));
    }

    @GetMapping("/shipments/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerShipmentResponse> shipment(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(portalService.shipment(authentication, id));
    }

    @GetMapping("/shipments/{id}/tracking")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ShipmentTrackingResponse> shipmentTracking(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(portalService.shipmentTracking(authentication, id));
    }

    @PostMapping("/shipments/{id}/delivery-otp/resend")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> resendDeliveryOtp(Authentication authentication,
                                                   @PathVariable Long id) {
        portalService.resendDeliveryOtp(authentication, id);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/shipments/{id}/returns")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerReturnResponse> requestReturn(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody CreateCustomerReturnRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(returnService.request(authentication, id, request));
    }

    @GetMapping("/returns")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<CustomerReturnResponse>> customerReturns(
            Authentication authentication) {
        return ResponseEntity.ok(returnService.customerReturns(authentication));
    }

    @GetMapping("/returns/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerReturnResponse> customerReturn(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(returnService.customerReturn(authentication, id));
    }

    @GetMapping("/returns/{id}/locations")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<CustomerReturnLocationResponse>> customerReturnLocations(
            Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(
                returnService.customerLocationHistory(authentication, id));
    }

    public record MessageResponse(String message) {}
}
