package com.manzilflow.ondemand.controller;

import com.manzilflow.ondemand.service.GoEventHub;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class GoEventsController {

    private final GoEventHub hub;

    public GoEventsController(GoEventHub hub) {
        this.hub = hub;
    }

    @GetMapping(value = "/go/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('CUSTOMER','DRIVER')")
    public SseEmitter events() {
        return hub.subscribe();
    }
}
