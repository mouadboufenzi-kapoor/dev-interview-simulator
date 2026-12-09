package com.interview.simulator.admin.profile.controller;

import com.interview.simulator.admin.profile.dto.AdminProfileRequest;
import com.interview.simulator.admin.profile.dto.AdminProfileResponse;
import com.interview.simulator.admin.profile.dto.PlacementPositionsRequest;
import com.interview.simulator.admin.profile.dto.PlacementPositionsResponse;
import com.interview.simulator.admin.profile.service.AdminPlacementPositionService;
import com.interview.simulator.admin.profile.service.AdminProfileService;
import com.interview.simulator.category.dto.CategoryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/admin/profiles")
public class AdminProfileController {

    private final AdminProfileService adminProfileService;
    private final AdminPlacementPositionService adminPlacementPositionService;

    public AdminProfileController(
            AdminProfileService adminProfileService,
            AdminPlacementPositionService adminPlacementPositionService) {
        this.adminProfileService = adminProfileService;
        this.adminPlacementPositionService = adminPlacementPositionService;
    }

    @GetMapping
    public List<AdminProfileResponse> getAllProfiles() {
        return adminProfileService.getAllProfiles();
    }

    @GetMapping("/{id}/categories")
    public List<CategoryResponse> getCategories(@PathVariable @Positive Long id) {
        return adminProfileService.getCategories(id);
    }

    @PostMapping
    public ResponseEntity<AdminProfileResponse> create(@Valid @RequestBody AdminProfileRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminProfileService.create(request));
    }

    @PutMapping("/{id}")
    public AdminProfileResponse update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody AdminProfileRequest request) {
        return adminProfileService.update(id, request);
    }

    @GetMapping("/{id}/placement-positions")
    public PlacementPositionsResponse getPlacementPositions(@PathVariable @Positive Long id) {
        return adminPlacementPositionService.getPositions(id);
    }

    @PutMapping("/{id}/placement-positions")
    public PlacementPositionsResponse replacePlacementPositions(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PlacementPositionsRequest request) {
        return adminPlacementPositionService.replace(id, request);
    }

    @PatchMapping("/{id}/active")
    public AdminProfileResponse setActive(
            @PathVariable @Positive Long id,
            @RequestParam boolean active) {
        return adminProfileService.setActive(id, active);
    }
}
