package com.interview.simulator.admin.placement.dto;

import java.util.List;

public record ShowcaseApplyRequest(
        List<Item> items
) {

    public record Item(
            Long challengeId,
            String context,
            String question,
            String explanation,
            List<Option> options
    ) {
    }

    public record Option(
            Integer displayOrder,
            String content
    ) {
    }
}
