package com.interview.simulator.admin.quality.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record QualitySummary(
        long scanned,
        long easy,
        long medium,
        long fine,
        long suspicious,
        double averageScore,
        Map<String, Long> reasons,
        List<ProfileQuality> profiles,
        LocalDateTime scannedAt) {

    public record ProfileQuality(String code, String name, long scanned, long easy, double averageScore) {
    }
}
