package com.interview.simulator.admin.placement.dto;

import java.util.List;

public record ShowcaseApplyResponse(
        int applied,
        List<Skipped> skipped
) {

    public record Skipped(
            Long challengeId,
            String reason
    ) {
    }
}
