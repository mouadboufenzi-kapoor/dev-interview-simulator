package com.interview.simulator.assistant.daily;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant/daily-challenge")
public class DailyChallengeController {

    private final DailyChallengeService dailyChallengeService;

    public DailyChallengeController(DailyChallengeService dailyChallengeService) {
        this.dailyChallengeService = dailyChallengeService;
    }

    @GetMapping
    public DailyChallengeResponse today(@RequestParam(required = false) Long profileId) {
        return dailyChallengeService.today(profileId);
    }

    @PostMapping("/answer")
    public DailyChallengeResponse answer(@Valid @RequestBody DailyChallengeAnswerRequest request) {
        return dailyChallengeService.answer(request);
    }
}
