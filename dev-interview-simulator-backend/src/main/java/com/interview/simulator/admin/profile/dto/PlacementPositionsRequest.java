package com.interview.simulator.admin.profile.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PlacementPositionsRequest(
        @NotNull(message = "La liste des positions est obligatoire.")
        @Size(min = 1, max = 10, message = "Le mini-test doit contenir entre 1 et 10 positions.")
        List<@Valid PlacementPositionRequest> positions
) {}
