package com.manzilflow.auth.controller;


import com.manzilflow.auth.dto.request.DriverCodeRequest;
import com.manzilflow.auth.dto.request.DriverVerifyRequest;
import com.manzilflow.auth.service.DriverAuthService;
import com.manzilflow.auth.dto.request.LoginRequest;
import com.manzilflow.auth.dto.request.RegisterCompanyRequest;
import com.manzilflow.auth.dto.response.AuthResponse;
import com.manzilflow.auth.dto.response.LoginChallengeResponse;
import com.manzilflow.auth.dto.request.VerifyLoginOtpRequest;
import com.manzilflow.auth.service.AuthService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import com.manzilflow.security.revocation.service.TokenRevocationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final TokenRevocationService tokenRevocationService;
    private final DriverAuthService driverAuthService;

    public AuthController(AuthService authService,
                          TokenRevocationService tokenRevocationService,
                          DriverAuthService driverAuthService) {
        this.authService = authService;
        this.tokenRevocationService = tokenRevocationService;
        this.driverAuthService = driverAuthService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterCompanyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.registerCompany(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginChallengeResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return ResponseEntity.accepted().body(
                authService.login(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/verify-login")
    public ResponseEntity<AuthResponse> verifyLogin(
            @Valid @RequestBody VerifyLoginOtpRequest request) {
        return ResponseEntity.ok(authService.verifyLogin(request));
    }

    @PostMapping("/driver/request-otp")
    public ResponseEntity<Void> requestDriverCode(
            @Valid @RequestBody DriverCodeRequest request, HttpServletRequest httpRequest) {
        driverAuthService.requestCode(request.phoneNumber(), httpRequest.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/driver/verify")
    public ResponseEntity<AuthResponse> verifyDriver(
            @Valid @RequestBody DriverVerifyRequest request, HttpServletRequest httpRequest) {
        return ResponseEntity.ok(driverAuthService.verify(
                request.phoneNumber(), request.code(), httpRequest.getRemoteAddr()));
    }

    @PostMapping("/logout")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            tokenRevocationService.revoke(authorization.substring(7));
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }
}
