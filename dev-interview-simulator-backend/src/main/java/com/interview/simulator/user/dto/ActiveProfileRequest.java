package com.interview.simulator.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ActiveProfileRequest(
        @NotNull @Positive Long profileId
) {}
