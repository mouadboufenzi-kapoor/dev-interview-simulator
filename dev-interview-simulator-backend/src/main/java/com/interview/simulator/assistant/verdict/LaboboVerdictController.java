package com.interview.simulator.assistant.verdict;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
public class LaboboVerdictController {

    private final LaboboVerdictService verdictService;

    public LaboboVerdictController(LaboboVerdictService verdictService) {
        this.verdictService = verdictService;
    }

    @GetMapping("/verdict")
    public LaboboVerdictResponse verdict() {
        return verdictService.verdict();
    }
}
