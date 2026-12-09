package com.interview.simulator.user.dto;

public record ProfileLevelResponse(
        Long profileId,
        String code,
        String name,
        String level
) {
}
