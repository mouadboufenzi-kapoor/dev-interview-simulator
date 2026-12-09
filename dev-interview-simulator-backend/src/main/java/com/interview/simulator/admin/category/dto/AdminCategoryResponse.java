package com.interview.simulator.admin.category.dto;

import java.util.List;

public record AdminCategoryResponse(
        Long id,
        String name,
        String description,
        List<Long> profileIds,
        long challengeCount,
        long placementCount
) {}
