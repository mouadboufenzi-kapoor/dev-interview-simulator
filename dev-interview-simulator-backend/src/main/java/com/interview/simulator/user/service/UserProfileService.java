package com.interview.simulator.user.service;

import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {

    private final UserResolver userResolver;
    private final UserRepository userRepository;
    private final ProfileService profileService;

    public UserProfileService(
            UserResolver userResolver,
            UserRepository userRepository,
            ProfileService profileService) {
        this.userResolver = userResolver;
        this.userRepository = userRepository;
        this.profileService = profileService;
    }

    @Transactional(readOnly = true)
    public ProfileResponse getActiveProfile() {
        User user = currentAuthenticatedUser();
        Profile profile = profileService.resolveLoginProfile(user);
        if (profile == null) {
            throw new ResourceNotFoundException("Profil non trouvé.");
        }
        return profileService.toResponse(profile);
    }

    @Transactional(readOnly = true)
    public boolean isProfileIntroSeen() {
        return currentAuthenticatedUser().isProfileIntroSeen();
    }

    @Transactional
    public void markProfileIntroSeen() {
        User user = currentAuthenticatedUser();
        if (user.isProfileIntroSeen()) {
            return;
        }
        user.setProfileIntroSeen(true);
        userRepository.save(user);
    }

    @Transactional
    public ProfileResponse updateActiveProfile(Long profileId) {
        User user = currentAuthenticatedUser();
        Profile profile = profileService.requireSelectableProfile(profileId);
        user.setActiveProfile(profile);
        userRepository.save(user);
        return profileService.toResponse(profile);
    }

    private User currentAuthenticatedUser() {
        return userResolver.currentAuthenticatedOrNull()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentification requise pour changer de profil."));
    }
}
