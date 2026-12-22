package com.interview.simulator.analytics.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.interview.simulator.analytics.service.AnalyticsEventService;
import com.interview.simulator.analytics.service.AnalyticsRateLimiter;
import com.interview.simulator.analytics.service.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
public class AnalyticsEventController {

    private final AnalyticsEventService analyticsEventService;
    private final AnalyticsRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public AnalyticsEventController(
            AnalyticsEventService analyticsEventService,
            AnalyticsRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver) {
        this.analyticsEventService = analyticsEventService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping
    public ResponseEntity<Void> record(
            @RequestBody(required = false) JsonNode payload,
            HttpServletRequest request) {
        if (rateLimiter.allow(clientIpResolver.resolve(request))) {
            analyticsEventService.record(payload);
        }
        return ResponseEntity.noContent().build();
    }
}
