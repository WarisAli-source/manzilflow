package com.manzilflow.ondemand.controller;

import com.manzilflow.ondemand.dto.GoProfileDtos.*;
import com.manzilflow.ondemand.service.GoProfileService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/go/me")
@PreAuthorize("hasRole('CUSTOMER')")
public class GoProfileController {

    private final GoProfileService service;

    public GoProfileController(GoProfileService service) {
        this.service = service;
    }

    @GetMapping
    public ProfileResponse get(Authentication authentication) {
        return service.get(authentication);
    }

    @PutMapping
    public ProfileResponse save(Authentication authentication, @Valid @RequestBody ProfileRequest request) {
        return service.save(authentication, request);
    }

    @PutMapping("/places")
    public ProfileResponse savePlace(Authentication authentication, @Valid @RequestBody PlaceRequest request) {
        return service.savePlace(authentication, request);
    }

    @DeleteMapping("/places/{id}")
    public ProfileResponse deletePlace(Authentication authentication, @PathVariable Long id) {
        return service.deletePlace(authentication, id);
    }
}
