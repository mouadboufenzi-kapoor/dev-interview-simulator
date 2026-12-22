package com.interview.simulator.auth.service;

import com.interview.simulator.auth.dto.AuthResponse;
import com.interview.simulator.auth.dto.LoginRequest;
import com.interview.simulator.auth.dto.RegisterRequest;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private ProfileService profileService;

    @Mock
    private GoogleIdTokenVerifier googleIdTokenVerifier;

    @Mock
    private LoginAttemptLimiter loginAttemptLimiter;

    @InjectMocks
    private AuthService authService;

    private User mockUser;

    @BeforeEach
    void setUp() {
        mockUser = new User("testuser", "test@example.com");
        mockUser.setPasswordHash("hashed_password");
        mockUser.setRole(UserRole.USER);
    }

    @Test
    void register_ShouldCreateUserWithUserRole() {
        RegisterRequest request = new RegisterRequest("newuser", "new@example.com", "password123");

        when(userRepository.existsByUsername("newuser")).thenReturn(false);
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed_password");
        when(jwtService.generateToken(any(User.class))).thenReturn("mock_token");

        AuthResponse response = authService.register(request);

        assertNotNull(response);
        assertEquals("mock_token", response.token());
        assertEquals("newuser", response.username());
        assertEquals(UserRole.USER.name(), response.role());
        verify(userRepository, times(1)).save(any(User.class));
    }

    @Test
    void register_ShouldThrowExceptionWhenUsernameExists() {
        RegisterRequest request = new RegisterRequest("existinguser", "new@example.com", "password123");
        when(userRepository.existsByUsername("existinguser")).thenReturn(true);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> {
            authService.register(request);
        });

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void login_ShouldReturnAuthResponseOnSuccess() {
        LoginRequest request = new LoginRequest("testuser", "password123");
        Authentication auth = mock(Authentication.class);

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(auth.getName()).thenReturn("testuser");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(mockUser));
        when(jwtService.generateToken(mockUser)).thenReturn("mock_token");

        AuthResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("mock_token", response.token());
        assertEquals("testuser", response.username());
        verify(loginAttemptLimiter).checkAllowed("testuser");
        verify(loginAttemptLimiter).reset("testuser");
    }

    @Test
    void login_ShouldRecordFailureWhenCredentialsAreInvalid() {
        LoginRequest request = new LoginRequest("testuser", "wrong-password");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("bad credentials"));

        assertThrows(BadCredentialsException.class, () -> authService.login(request));

        verify(loginAttemptLimiter).recordFailure("testuser");
        verify(loginAttemptLimiter, never()).reset(anyString());
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void login_ShouldFailFastWhenAccountIsBlocked() {
        LoginRequest request = new LoginRequest("testuser", "password123");
        doThrow(new RateLimitExceededException(900L, LoginAttemptLimiter.RATE_LIMIT_MESSAGE))
                .when(loginAttemptLimiter).checkAllowed("testuser");

        assertThrows(RateLimitExceededException.class, () -> authService.login(request));

        verifyNoInteractions(authenticationManager);
    }

    @Test
    void login_ShouldFallBackToDeveloperWhenActiveProfileIsInactive() {
        LoginRequest request = new LoginRequest("testuser", "password123");
        Authentication auth = mock(Authentication.class);
        Profile developer = profile(1L, "DEVELOPER");
        Profile inactive = profile(2L, "DATA");
        inactive.setActive(false);
        mockUser.setActiveProfile(inactive);

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(auth.getName()).thenReturn("testuser");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(mockUser));
        when(profileService.resolveLoginProfile(mockUser)).thenReturn(developer);
        when(jwtService.generateToken(mockUser)).thenReturn("mock_token");

        AuthResponse response = authService.login(request);

        assertEquals("DEVELOPER", response.activeProfile());
        assertEquals("DEVELOPER", mockUser.getActiveProfile().getCode());
        verify(userRepository).save(mockUser);
    }

    @Test
    void login_ShouldNotWriteWhenActiveProfileIsValid() {
        LoginRequest request = new LoginRequest("testuser", "password123");
        Authentication auth = mock(Authentication.class);
        Profile developer = profile(1L, "DEVELOPER");
        mockUser.setActiveProfile(developer);

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(auth.getName()).thenReturn("testuser");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(mockUser));
        when(profileService.resolveLoginProfile(mockUser)).thenReturn(developer);
        when(jwtService.generateToken(mockUser)).thenReturn("mock_token");

        authService.login(request);

        verify(userRepository, never()).save(any(User.class));
    }

    private Profile profile(Long id, String code) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }

    private GoogleIdTokenVerifier.GoogleProfile googleProfile(String sub, String email) {
        return new GoogleIdTokenVerifier.GoogleProfile(sub, email, "Prénom", "Nom", null);
    }

    @Test
    void googleLogin_ShouldReuseExistingUserWhenGoogleSubKnown() {
        when(googleIdTokenVerifier.verify("id-token")).thenReturn(googleProfile("sub-123", "test@example.com"));
        when(userRepository.findByGoogleSub("sub-123")).thenReturn(Optional.of(mockUser));
        when(jwtService.generateToken(mockUser)).thenReturn("mock_token");

        AuthResponse response = authService.googleLogin("id-token");

        assertEquals("mock_token", response.token());
        assertEquals("testuser", response.username());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void googleLogin_ShouldRejectPasswordAccountNotLinkedToGoogle() {
        when(googleIdTokenVerifier.verify("id-token")).thenReturn(googleProfile("sub-123", "test@example.com"));
        when(userRepository.findByGoogleSub("sub-123")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(mockUser));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> authService.googleLogin("id-token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("Un compte existe déjà avec cet e-mail. Connecte-toi avec ton mot de passe.",
                exception.getReason());
        assertNull(mockUser.getGoogleSub());
        verify(userRepository, never()).save(any(User.class));
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void googleLogin_ShouldKeepWorkingForAccountAlreadyLinkedToGoogle() {
        User linked = new User("linked", "test@example.com");
        linked.setGoogleSub("sub-old");
        linked.setRole(UserRole.USER);
        when(googleIdTokenVerifier.verify("id-token")).thenReturn(googleProfile("sub-new", "test@example.com"));
        when(userRepository.findByGoogleSub("sub-new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(linked));
        when(jwtService.generateToken(linked)).thenReturn("mock_token");

        AuthResponse response = authService.googleLogin("id-token");

        assertEquals("mock_token", response.token());
        verify(userRepository).save(linked);
    }

    @Test
    void googleLogin_ShouldCreateGoogleOnlyUserWhenEmailUnknown() {
        when(googleIdTokenVerifier.verify("id-token"))
                .thenReturn(googleProfile("sub-123", "new.user@example.com"));
        when(userRepository.findByGoogleSub("sub-123")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("new.user")).thenReturn(false);
        when(jwtService.generateToken(any(User.class))).thenReturn("mock_token");

        AuthResponse response = authService.googleLogin("id-token");

        assertEquals("mock_token", response.token());
        assertEquals("new.user", response.username());
        verify(userRepository).save(argThat(user ->
                "sub-123".equals(user.getGoogleSub())
                        && user.getPasswordHash() == null
                        && user.getRole() == UserRole.USER));
    }

    @Test
    void googleLogin_ShouldUniquifyUsernameOnCollision() {
        when(googleIdTokenVerifier.verify("id-token"))
                .thenReturn(googleProfile("sub-123", "taken@example.com"));
        when(userRepository.findByGoogleSub("sub-123")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("taken@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("taken")).thenReturn(true);
        when(userRepository.existsByUsername("taken2")).thenReturn(false);
        when(jwtService.generateToken(any(User.class))).thenReturn("mock_token");

        AuthResponse response = authService.googleLogin("id-token");

        assertEquals("taken2", response.username());
    }
}
