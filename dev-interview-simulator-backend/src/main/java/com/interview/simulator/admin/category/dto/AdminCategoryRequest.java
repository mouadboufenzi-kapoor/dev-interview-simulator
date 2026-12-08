package com.interview.simulator.admin.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record AdminCategoryRequest(
        @NotBlank(message = "Le nom de la catégorie est obligatoire.")
        @Size(max = 80, message = "Le nom de la catégorie ne peut pas dépasser 80 caractères.")
        String name,
        @Size(max = 500, message = "La description ne peut pas dépasser 500 caractères.")
        String description,
        Set<@Positive Long> profileIds
) {}
