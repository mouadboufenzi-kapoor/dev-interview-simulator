package com.interview.simulator.auth.service;

import com.interview.simulator.auth.dto.AuthResponse;
import com.interview.simulator.auth.dto.LoginRequest;
import com.interview.simulator.auth.dto.RegisterRequest;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    public static final String DEFAULT_PROFILE_CODE = "DEVELOPER";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final ProfileRepository profileRepository;
    private final ProfileService profileService;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final LoginAttemptLimiter loginAttemptLimiter;

    public AuthService(UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            ProfileRepository profileRepository,
            ProfileService profileService,
            GoogleIdTokenVerifier googleIdTokenVerifier,
            LoginAttemptLimiter loginAttemptLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.profileRepository = profileRepository;
        this.profileService = profileService;
        this.googleIdTokenVerifier = googleIdTokenVerifier;
        this.loginAttemptLimiter = loginAttemptLimiter;
    }

    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username déjà utilisé.");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email déjà utilisé.");
        }

        User user = new User(request.username(), request.email());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.USER);
        profileRepository.findByCode(DEFAULT_PROFILE_CODE).ifPresent(profile -> {
            user.getProfiles().add(profile);
            user.setActiveProfile(profile);
        });
        userRepository.save(user);
        return toResponse(user, true);
    }

    public AuthResponse login(LoginRequest request) {
        loginAttemptLimiter.checkAllowed(request.usernameOrEmail());
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.usernameOrEmail(),
                            request.password()
                    )
            );
        } catch (AuthenticationException exception) {
            loginAttemptLimiter.recordFailure(request.usernameOrEmail());
            throw exception;
        }

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Utilisateur introuvable."
                ));
        loginAttemptLimiter.reset(request.usernameOrEmail());
        if (applyActiveProfileFallback(user)) {
            userRepository.save(user);
        }
        return toResponse(user, false);
    }

    public AuthResponse googleLogin(String idToken) {
        GoogleIdTokenVerifier.GoogleProfile google = googleIdTokenVerifier.verify(idToken);

        java.util.Optional<User> bySub = userRepository.findByGoogleSub(google.sub());
        if (bySub.isPresent()) {
            User existing = bySub.get();
            if (applyActiveProfileFallback(existing)) {
                userRepository.save(existing);
            }
            return toResponse(existing, false);
        }

        java.util.Optional<User> byEmail = userRepository.findByEmail(google.email());
        if (byEmail.isPresent()) {
            User existing = byEmail.get();
            if (existing.getGoogleSub() == null && hasPassword(existing)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Un compte existe déjà avec cet e-mail. Connecte-toi avec ton mot de passe."
                );
            }
            existing.setGoogleSub(google.sub());
            if (google.picture() != null && !google.picture().isBlank()) {
                existing.setPictureUrl(google.picture());
            }
            applyActiveProfileFallback(existing);
            userRepository.save(existing);
            return toResponse(existing, false);
        }

        User user = new User(resolveUniqueUsername(google), google.email());
        user.setGoogleSub(google.sub());
        user.setPictureUrl(google.picture());
        user.setRole(UserRole.USER);
        profileRepository.findByCode(DEFAULT_PROFILE_CODE).ifPresent(profile -> {
            user.getProfiles().add(profile);
            user.setActiveProfile(profile);
        });
        userRepository.save(user);
        return toResponse(user, true);
    }

    private boolean hasPassword(User user) {
        return user.getPasswordHash() != null && !user.getPasswordHash().isBlank();
    }

    private String resolveUniqueUsername(GoogleIdTokenVerifier.GoogleProfile google) {
        String localPart = google.email().substring(0, google.email().indexOf('@'))
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9._-]", "");
        if (localPart.isEmpty()) {
            localPart = "user";
        }
        String candidate = localPart;
        int suffix = 2;
        while (userRepository.existsByUsername(candidate)) {
            candidate = localPart + suffix;
            suffix++;
        }
        return candidate;
    }

    private boolean applyActiveProfileFallback(User user) {
        Profile resolved = profileService.resolveLoginProfile(user);
        if (resolved != null && !resolved.equals(user.getActiveProfile())) {
            user.setActiveProfile(resolved);
            return true;
        }
        return false;
    }

    private AuthResponse toResponse(User user, boolean newUser) {
        return new AuthResponse(
                jwtService.generateToken(user),
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getRole().name(),
                user.getActiveProfile() != null ? user.getActiveProfile().getName() : null,
                newUser
        );
    }
}
