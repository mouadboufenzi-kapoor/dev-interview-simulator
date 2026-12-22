package com.interview.simulator.admin.assistant.controller;

import com.interview.simulator.admin.assistant.dto.AssistantStatsResponse;
import com.interview.simulator.admin.assistant.service.AdminAssistantStatsService;
import com.interview.simulator.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/assistant")
public class AdminAssistantStatsController {

    private static final String INVALID_DAYS_MESSAGE = "La période demandée doit être 1, 7 ou 30 jours.";

    private final AdminAssistantStatsService statsService;

    public AdminAssistantStatsController(AdminAssistantStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/stats")
    public AssistantStatsResponse getStats(@RequestParam(defaultValue = "7") int days) {
        if (!AdminAssistantStatsService.ALLOWED_DAYS.contains(days)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, INVALID_DAYS_MESSAGE);
        }
        return statsService.getStats(days);
    }
}
