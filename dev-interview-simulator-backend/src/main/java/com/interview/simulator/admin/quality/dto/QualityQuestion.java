package com.interview.simulator.admin.quality.dto;

import java.util.List;

public record QualityQuestion(
        long id,
        String title,
        String type,
        String difficulty,
        List<String> profiles,
        int score,
        List<String> reasons,
        int answers,
        Double successRate) {
}
