package com.manzilflow.ondemand.controller;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.manzilflow.ondemand.dto.GoDtos.*;
import com.manzilflow.ondemand.dto.GoChatDtos.MessageResponse;
import com.manzilflow.ondemand.dto.GoChatDtos.SendMessageRequest;
import com.manzilflow.ondemand.service.GoDriverService;
import com.manzilflow.ondemand.service.GoChatService;
import com.manzilflow.ondemand.service.GoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class GoController {

    private final GoService service;
    private final GoDriverService driverService;
    private final GoChatService chatService;

    public GoController(GoService service, GoDriverService driverService, GoChatService chatService) {
        this.service = service;
        this.driverService = driverService;
        this.chatService = chatService;
    }

    // customer

    @PostMapping("/go/quote")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<QuoteLine> quote(@Valid @RequestBody QuoteRequest request) {
        return service.quote(request);
    }

    @PostMapping("/go/orders")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderResponse> create(Authentication authentication,
                                                @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(authentication, request));
    }

    @GetMapping("/go/orders")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<OrderResponse> list(Authentication authentication) {
        return service.list(authentication);
    }

    @GetMapping("/go/orders/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse get(Authentication authentication, @PathVariable Long id) {
        return service.get(authentication, id);
    }

    @PostMapping("/go/orders/{id}/cancel")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse cancel(Authentication authentication, @PathVariable Long id,
                                @Valid @RequestBody(required = false) CancelRequest request) {
        return service.cancel(authentication, id, request == null ? null : request.reason());
    }

    @PostMapping("/go/orders/{id}/rating")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse rate(Authentication authentication, @PathVariable Long id,
                              @Valid @RequestBody RatingRequest request) {
        return service.rate(authentication, id, request.rating());
    }

    @GetMapping("/go/orders/{id}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<MessageResponse> customerMessages(Authentication authentication, @PathVariable Long id) {
        return chatService.customerMessages(authentication, id);
    }

    @PostMapping("/go/orders/{id}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<MessageResponse> customerSend(Authentication authentication, @PathVariable Long id,
                                                         @Valid @RequestBody SendMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(chatService.customerSend(authentication, id, request));
    }

    // driver

    @GetMapping("/go/driver/jobs")
    @PreAuthorize("hasRole('DRIVER')")
    public List<OrderResponse> jobs(Authentication authentication) {
        return driverService.driverJobs(authentication);
    }

    @GetMapping("/go/driver/me")
    @PreAuthorize("hasRole('DRIVER')")
    public DriverProfile driverMe(Authentication authentication) {
        return driverService.driverProfile(authentication);
    }

    @PostMapping("/go/driver/online")
    @PreAuthorize("hasRole('DRIVER')")
    public DriverProfile online(Authentication authentication, @RequestBody OnlineRequest request) {
        return driverService.setOnline(authentication, request);
    }

    @PutMapping("/go/driver/vehicle")
    @PreAuthorize("hasRole('DRIVER')")
    public DriverProfile vehicle(Authentication authentication, @Valid @RequestBody VehicleRequest request) {
        return driverService.updateVehicle(authentication, request);
    }

    @PostMapping("/go/driver/jobs/{id}/release")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<Void> release(Authentication authentication, @PathVariable Long id) {
        driverService.release(authentication, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/go/driver/available")
    @PreAuthorize("hasRole('DRIVER')")
    public List<AvailableJob> available(Authentication authentication) {
        return driverService.availableJobs(authentication);
    }

    @PostMapping("/go/driver/jobs/{id}/accept")
    @PreAuthorize("hasRole('DRIVER')")
    public OrderResponse accept(Authentication authentication, @PathVariable Long id) {
        return driverService.accept(authentication, id);
    }

    @PostMapping("/go/driver/jobs/{id}/pickup")
    @PreAuthorize("hasRole('DRIVER')")
    public OrderResponse pickup(Authentication authentication, @PathVariable Long id) {
        return driverService.pickup(authentication, id);
    }

    @PostMapping("/go/driver/jobs/{id}/location")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<Void> location(Authentication authentication, @PathVariable Long id,
                                         @Valid @RequestBody LocationRequest request) {
        driverService.location(authentication, id, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/go/driver/jobs/{id}/deliver")
    @PreAuthorize("hasRole('DRIVER')")
    public OrderResponse deliver(Authentication authentication, @PathVariable Long id,
                                 @Valid @RequestBody DeliverRequest request) {
        return driverService.deliver(authentication, id, request.code());
    }

    @GetMapping("/go/driver/jobs/{id}/messages")
    @PreAuthorize("hasRole('DRIVER')")
    public List<MessageResponse> driverMessages(Authentication authentication, @PathVariable Long id) {
        return chatService.driverMessages(authentication, id);
    }

    @PostMapping("/go/driver/jobs/{id}/messages")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<MessageResponse> driverSend(Authentication authentication, @PathVariable Long id,
                                                       @Valid @RequestBody SendMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(chatService.driverSend(authentication, id, request));
    }

    // super admin

    @GetMapping("/platform/go/orders")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<OrderResponse> allOrders() {
        return service.allOrders();
    }

    @GetMapping("/platform/go/orders/page")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Page<OrderResponse> allOrdersPage(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        return service.allOrders(PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id")));
    }

    @GetMapping("/platform/go/drivers")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<DriverOption> drivers() {
        return service.availableDrivers();
    }

    @PostMapping("/platform/go/orders/{id}/assign")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public OrderResponse assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return service.assign(id, request.driverId());
    }

    @PostMapping("/platform/go/orders/{id}/cancel")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public OrderResponse adminCancel(@PathVariable Long id,
                                     @Valid @RequestBody(required = false) CancelRequest request) {
        return service.adminCancel(id, request == null ? null : request.reason());
    }

    @GetMapping("/platform/go/fares")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<FareResponse> fares() {
        return service.fareRules();
    }

    @PutMapping("/platform/go/fares/{vehicleType}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public FareResponse updateFare(@PathVariable String vehicleType,
                                   @Valid @RequestBody FareRequest request) {
        return service.updateFare(vehicleType, request);
    }

    @GetMapping("/go/driver/trips")
    @PreAuthorize("hasRole('DRIVER')")
    public Page<OrderResponse> trips(Authentication authentication,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        return driverService.trips(authentication, PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id")));
    }

    @GetMapping("/go/driver/earnings")
    @PreAuthorize("hasRole('DRIVER')")
    public DriverEarnings earnings(Authentication authentication) {
        return driverService.earnings(authentication);
    }

    @PostMapping("/go/driver/jobs/{id}/rate-customer")
    @PreAuthorize("hasRole('DRIVER')")
    public OrderResponse rateCustomer(Authentication authentication, @PathVariable Long id,
                                      @Valid @RequestBody RatingRequest request) {
        return driverService.rateCustomer(authentication, id, request.rating());
    }
}
