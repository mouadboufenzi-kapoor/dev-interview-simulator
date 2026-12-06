package com.interview.simulator.user.controller;

import com.interview.simulator.user.dto.ProfileLevelResponse;
import com.interview.simulator.user.service.UserLevelService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/user/profile-levels")
public class UserProfileLevelController {

    private final UserLevelService userLevelService;

    public UserProfileLevelController(UserLevelService userLevelService) {
        this.userLevelService = userLevelService;
    }

    @GetMapping
    public List<ProfileLevelResponse> getProfileLevels() {
        return userLevelService.getProfileLevels();
    }
}
