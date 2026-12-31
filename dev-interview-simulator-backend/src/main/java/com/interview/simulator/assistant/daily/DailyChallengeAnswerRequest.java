package com.interview.simulator.assistant.daily;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record DailyChallengeAnswerRequest(
        @NotNull @Positive Long dailyChallengeId,
        @NotNull @Positive Long optionId
) {}
