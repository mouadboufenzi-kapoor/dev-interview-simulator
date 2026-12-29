package com.interview.simulator.user.service;

import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileCoverageService;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserProfileServiceTest {

    private final UserResolver userResolver = mock(UserResolver.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ProfileRepository profileRepository = mock(ProfileRepository.class);
    private final ProfilePlacementPositionRepository positionRepository =
            mock(ProfilePlacementPositionRepository.class);
    private final ChallengeRepository challengeRepository = mock(ChallengeRepository.class);
    private final ProfileService profileService = new ProfileService(
            profileRepository, positionRepository, challengeRepository,
            new ProfileCoverageService(challengeRepository), false, 20, 3);
    private final UserProfileService service = new UserProfileService(
            userResolver, userRepository, profileService);

    @Test
    void patchRefusesAnotherProfileWhenMultiProfileFlagIsOff() {
        User user = user();
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(2L)).thenReturn(Optional.of(profile(2L, "DATA", true)));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.updateActiveProfile(2L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertNull(user.getActiveProfile());
        verify(userRepository, never()).save(any());
    }

    @Test
    void patchAcceptsDeveloperWhenMultiProfileFlagIsOff() {
        User user = user();
        Profile developer = profile(1L, "DEVELOPER", true);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ProfileResponse response = service.updateActiveProfile(1L);

        assertEquals("DEVELOPER", response.code());
        assertEquals("DEVELOPER", user.getActiveProfile().getCode());
        verify(userRepository).save(user);
    }

    @Test
    void patchRefusesUnknownProfile() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user()));
        when(profileRepository.findById(9L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> service.updateActiveProfile(9L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    void patchRefusesInactiveProfile() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user()));
        when(profileRepository.findById(1L)).thenReturn(Optional.of(profile(1L, "DEVELOPER", false)));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.updateActiveProfile(1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    void patchRejectsUnauthenticatedCaller() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.updateActiveProfile(1L));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
        verifyNoInteractions(profileRepository);
    }

    @Test
    void readingActiveProfileDoesNotWrite() {
        User user = user();
        user.setActiveProfile(profile(1L, "DEVELOPER", true));
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        assertEquals("DEVELOPER", service.getActiveProfile().code());
        verify(userRepository, never()).save(any());
    }

    @Test
    void existingAccountHasNotSeenTheIntro() {
        User user = introUser(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        assertFalse(service.isProfileIntroSeen());
    }

    @Test
    void markingIntroSeenPersistsTheFlag() {
        User user = introUser(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        service.markProfileIntroSeen();

        assertTrue(user.isProfileIntroSeen());
        verify(userRepository).save(user);
    }

    @Test
    void markingIntroSeenTwiceDoesNotFail() {
        User user = introUser(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        service.markProfileIntroSeen();
        service.markProfileIntroSeen();

        assertTrue(user.isProfileIntroSeen());
        verify(userRepository, times(1)).save(user);
    }

    private User user() {
        User user = new User("tester", "tester@example.com");
        ReflectionTestUtils.setField(user, "id", 7L);
        return user;
    }

    private User introUser(boolean introSeen) {
        User user = new User("p25_user", "p25_user@example.com");
        user.setProfileIntroSeen(introSeen);
        return user;
    }

    private Profile profile(Long id, String code, boolean active) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setActive(active);
        return profile;
    }
}
