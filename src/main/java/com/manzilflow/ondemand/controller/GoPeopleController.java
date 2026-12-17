package com.manzilflow.ondemand.controller;

import java.util.List;

import com.manzilflow.ondemand.dto.GoPeopleDtos.*;
import com.manzilflow.ondemand.service.GoPeopleService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/go")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class GoPeopleController {

    private final GoPeopleService service;

    public GoPeopleController(GoPeopleService service) {
        this.service = service;
    }

    @GetMapping("/customers")
    public List<CustomerRow> customers(@RequestParam(required = false) String q) {
        return service.customers(q);
    }

    @GetMapping("/customers/{id}/orders")
    public List<OrderRow> customerOrders(@PathVariable Long id) {
        return service.customerOrders(id);
    }

    @PostMapping("/customers/{id}/block")
    public CustomerRow block(@PathVariable Long id) {
        return service.setBlocked(id, true);
    }

    @PostMapping("/customers/{id}/unblock")
    public CustomerRow unblock(@PathVariable Long id) {
        return service.setBlocked(id, false);
    }

    @GetMapping("/driver-applications/{id}/activity")
    public DriverActivity activity(@PathVariable Long id) {
        return service.driverActivity(id);
    }

    @PostMapping("/driver-applications/{id}/settlements")
    public DriverActivity settle(@PathVariable Long id, @jakarta.validation.Valid @RequestBody SettlementRequest request) {
        return service.recordSettlement(id, request);
    }
}
