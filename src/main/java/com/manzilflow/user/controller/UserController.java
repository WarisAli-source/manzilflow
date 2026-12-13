package com.manzilflow.user.controller;


import com.manzilflow.user.dto.request.CreateUserRequest;
import com.manzilflow.user.dto.request.UpdateUserRequest;
import com.manzilflow.user.dto.response.UserResponse;
import com.manzilflow.user.service.UserService;
import java.util.List;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('COMPANY_ADMIN')")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ResponseEntity<List<UserResponse>> list(Authentication authentication) {
        return ResponseEntity.ok(userService.list(authentication));
    }

    @PostMapping
    public ResponseEntity<UserResponse> create(
            Authentication authentication,
            @Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userService.create(authentication, request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<UserResponse> update(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request) {
        return ResponseEntity.ok(userService.update(authentication, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> disable(Authentication authentication,
                                        @PathVariable Long id) {
        userService.disable(authentication, id);
        return ResponseEntity.noContent().build();
    }
}
