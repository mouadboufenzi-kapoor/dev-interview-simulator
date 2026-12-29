package com.interview.simulator.profile.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import java.util.Set;

public record ProfileStackResponse(
    Long id,
    String code,
    String name,
    String stackName,
    String stackFramework,
    boolean available,
    Set<ChallengeType> allowedTypes
) {}
