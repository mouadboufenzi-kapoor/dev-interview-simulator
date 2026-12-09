package com.interview.simulator.profile.dto;

import com.interview.simulator.category.dto.CategoryResponse;
import com.interview.simulator.skill.dto.SkillResponse;

import java.util.List;

public record ProfileTopicsResponse(
    Long profileId,
    List<CategoryResponse> categories,
    List<SkillResponse> skills
) {}
