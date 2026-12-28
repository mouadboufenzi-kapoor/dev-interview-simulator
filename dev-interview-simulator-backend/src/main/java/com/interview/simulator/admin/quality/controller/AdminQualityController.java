package com.interview.simulator.admin.quality.controller;

import com.interview.simulator.admin.quality.dto.QualityQuestion;
import com.interview.simulator.admin.quality.dto.QualityScanResult;
import com.interview.simulator.admin.quality.dto.QualitySummary;
import com.interview.simulator.admin.quality.service.QualityRules;
import com.interview.simulator.admin.quality.service.QuestionQualityService;
import com.interview.simulator.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/admin/quality")
public class AdminQualityController {

    private static final String INVALID_REASON_MESSAGE = "Ce motif de qualité n'existe pas.";

    private final QuestionQualityService qualityService;

    public AdminQualityController(QuestionQualityService qualityService) {
        this.qualityService = qualityService;
    }

    @PostMapping("/scan")
    public QualityScanResult scan() {
        return qualityService.scan();
    }

    @GetMapping("/summary")
    public QualitySummary summary() {
        return qualityService.summary();
    }

    @GetMapping("/questions")
    public List<QualityQuestion> worst(
            @RequestParam(required = false) String profile,
            @RequestParam(required = false) String reason,
            @RequestParam(defaultValue = "20") int limit) {
        String profileCode = profile == null || profile.isBlank() ? null : profile.trim().toUpperCase(Locale.ROOT);
        String reasonCode = reason == null || reason.isBlank() ? null : reason.trim().toUpperCase(Locale.ROOT);
        if (reasonCode != null && !QualityRules.ALL_REASONS.contains(reasonCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, INVALID_REASON_MESSAGE);
        }
        return qualityService.worst(profileCode, reasonCode, limit);
    }
}
