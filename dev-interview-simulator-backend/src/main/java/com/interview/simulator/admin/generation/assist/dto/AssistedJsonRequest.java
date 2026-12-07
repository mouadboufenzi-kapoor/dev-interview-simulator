package com.interview.simulator.admin.generation.assist.dto;

import com.interview.simulator.challenge.entity.ContentStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record AssistedJsonRequest(
        @NotBlank @Size(max = 400_000) String json,
        ContentStatus status,
        Set<@Positive Long> profileIds) {
}