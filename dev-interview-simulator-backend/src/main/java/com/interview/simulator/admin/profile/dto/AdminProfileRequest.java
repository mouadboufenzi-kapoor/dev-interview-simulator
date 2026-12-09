package com.interview.simulator.admin.profile.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record AdminProfileRequest(
        @NotBlank String code,
        @NotBlank String name,
        String description,
        Boolean active,
        Set<ChallengeType> allowedTypes,
        @PositiveOrZero Integer displayOrder,
        Boolean announced,
        @Size(max = 2000, message = "Les consignes de génération ne peuvent pas dépasser 2000 caractères.")
        String generationGuidelines
) {}
