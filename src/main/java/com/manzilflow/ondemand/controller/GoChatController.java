package com.manzilflow.ondemand.controller;

import java.util.List;
import com.manzilflow.ondemand.dto.GoChatDtos.MessageResponse;
import com.manzilflow.ondemand.dto.GoChatDtos.SendMessageRequest;
import com.manzilflow.ondemand.service.GoChatService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class GoChatController {
    private final GoChatService chat;
    public GoChatController(GoChatService chat) { this.chat = chat; }
    @GetMapping("/go/orders/{id}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<MessageResponse> customerMessages(Authentication auth, @PathVariable Long id) { return chat.customerMessages(auth, id); }
    @PostMapping("/go/orders/{id}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<MessageResponse> customerSend(Authentication auth, @PathVariable Long id, @Valid @RequestBody SendMessageRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(chat.customerSend(auth, id, request)); }
    @GetMapping("/go/driver/jobs/{id}/messages")
    @PreAuthorize("hasRole('DRIVER')")
    public List<MessageResponse> driverMessages(Authentication auth, @PathVariable Long id) { return chat.driverMessages(auth, id); }
    @PostMapping("/go/driver/jobs/{id}/messages")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<MessageResponse> driverSend(Authentication auth, @PathVariable Long id, @Valid @RequestBody SendMessageRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(chat.driverSend(auth, id, request)); }
}