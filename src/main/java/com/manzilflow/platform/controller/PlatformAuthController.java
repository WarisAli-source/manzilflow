package com.manzilflow.platform.controller;

import com.manzilflow.platform.dto.PlatformDtos.OtpRequest;
import com.manzilflow.platform.dto.PlatformDtos.Session;
import com.manzilflow.platform.dto.PlatformDtos.VerifyRequest;
import com.manzilflow.platform.service.PlatformAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/auth")
public class PlatformAuthController {

    private final PlatformAuthService authService;

    public PlatformAuthController(PlatformAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/request-otp")
    public ResponseEntity<Void> requestOtp(@Valid @RequestBody OtpRequest request,
                                           HttpServletRequest httpRequest) {
        authService.requestCode(request.phoneNumber(), httpRequest.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/verify")
    public ResponseEntity<Session> verify(@Valid @RequestBody VerifyRequest request,
                                          HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.verify(
                request.phoneNumber(), request.code(), httpRequest.getRemoteAddr()));
    }
}
