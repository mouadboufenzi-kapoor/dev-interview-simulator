package com.interview.simulator.user.service;

import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTest {

    @Mock private UserResolver userResolver;
    @Mock private UserRepository userRepository;
    @Mock private ProfileService profileService;

    @InjectMocks private UserProfileService userProfileService;

    @Test
    void existingAccountHasNotSeenTheIntro() {
        User user = user(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        assertFalse(userProfileService.isProfileIntroSeen());
    }

    @Test
    void markingIntroSeenPersistsTheFlag() {
        User user = user(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        userProfileService.markProfileIntroSeen();

        assertTrue(user.isProfileIntroSeen());
        verify(userRepository).save(user);
    }

    @Test
    void markingIntroSeenTwiceDoesNotFail() {
        User user = user(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        userProfileService.markProfileIntroSeen();
        userProfileService.markProfileIntroSeen();

        assertTrue(user.isProfileIntroSeen());
        verify(userRepository, times(1)).save(user);
    }

    private static User user(boolean introSeen) {
        User user = new User("p25_user", "p25_user@example.com");
        user.setProfileIntroSeen(introSeen);
        return user;
    }
}
