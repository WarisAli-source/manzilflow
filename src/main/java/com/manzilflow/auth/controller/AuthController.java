package com.manzilflow.auth.controller;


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

    public AuthController(AuthService authService,
                          TokenRevocationService tokenRevocationService) {
        this.authService = authService;
        this.tokenRevocationService = tokenRevocationService;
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
