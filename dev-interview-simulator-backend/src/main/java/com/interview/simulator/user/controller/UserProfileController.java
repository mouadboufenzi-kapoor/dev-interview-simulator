package com.interview.simulator.user.controller;

import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.user.dto.ActiveProfileRequest;
import com.interview.simulator.user.service.UserProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/active-profile")
public class UserProfileController {

    private final UserProfileService userProfileService;

    public UserProfileController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    @GetMapping
    public ProfileResponse getActiveProfile() {
        return userProfileService.getActiveProfile();
    }

    @PatchMapping
    public ProfileResponse updateActiveProfile(@Valid @RequestBody ActiveProfileRequest request) {
        return userProfileService.updateActiveProfile(request.profileId());
    }
}
