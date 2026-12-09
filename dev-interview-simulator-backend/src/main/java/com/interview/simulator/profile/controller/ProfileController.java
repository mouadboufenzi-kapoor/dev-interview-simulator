package com.interview.simulator.profile.controller;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.profile.dto.ProfileTopicsResponse;
import com.interview.simulator.profile.service.ProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/profiles")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public List<ProfileResponse> getActiveProfiles() {
        return profileService.getActiveProfiles();
    }

    @GetMapping("/{id}/topics")
    public ProfileTopicsResponse getProfileTopics(
            @PathVariable Long id,
            @RequestParam(required = false) ChallengeType type,
            @RequestParam(required = false) DifficultyLevel difficulty) {
        return profileService.getProfileTopics(id, type, difficulty);
    }
}
