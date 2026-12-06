package com.interview.simulator.user.controller;

import com.interview.simulator.user.dto.ProfileIntroResponse;
import com.interview.simulator.user.service.UserProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/profile-intro")
public class UserProfileIntroController {

    private final UserProfileService userProfileService;

    public UserProfileIntroController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    @GetMapping
    public ProfileIntroResponse getProfileIntro() {
        return new ProfileIntroResponse(userProfileService.isProfileIntroSeen());
    }

    @PostMapping("/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markProfileIntroSeen() {
        userProfileService.markProfileIntroSeen();
    }
}
