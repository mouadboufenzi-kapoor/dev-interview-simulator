package com.interview.simulator.admin.placement.controller;

import com.interview.simulator.admin.placement.dto.ShowcaseApplyRequest;
import com.interview.simulator.admin.placement.dto.ShowcaseApplyResponse;
import com.interview.simulator.admin.placement.dto.ShowcaseCandidatesResponse;
import com.interview.simulator.admin.placement.dto.ShowcaseRestoreResponse;
import com.interview.simulator.admin.placement.service.PlacementShowcaseService;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/admin/placement/showcase")
public class AdminPlacementShowcaseController {

    private final PlacementShowcaseService placementShowcaseService;

    public AdminPlacementShowcaseController(PlacementShowcaseService placementShowcaseService) {
        this.placementShowcaseService = placementShowcaseService;
    }

    @GetMapping("/candidates")
    public ShowcaseCandidatesResponse candidates(
            @RequestParam @Positive Long profileId,
            @RequestParam @Positive Integer displayOrder,
            @RequestParam(defaultValue = "100") Integer count) {
        return placementShowcaseService.candidates(profileId, displayOrder, count);
    }

    @PostMapping("/apply")
    public ShowcaseApplyResponse apply(@RequestBody ShowcaseApplyRequest request) {
        return placementShowcaseService.apply(request);
    }

    @PostMapping("/restore/{challengeId}")
    public ShowcaseRestoreResponse restore(@PathVariable @Positive Long challengeId) {
        return placementShowcaseService.restore(challengeId);
    }
}
