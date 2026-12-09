package com.interview.simulator.admin.profile.service;

import com.interview.simulator.admin.profile.dto.AdminProfileRequest;
import com.interview.simulator.admin.profile.dto.AdminProfileResponse;
import com.interview.simulator.auth.service.AuthService;
import com.interview.simulator.category.dto.CategoryResponse;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AdminProfileService {

    private final ProfileRepository profileRepository;
    private final AdminPlacementPositionService placementPositionService;

    public AdminProfileService(
            ProfileRepository profileRepository,
            AdminPlacementPositionService placementPositionService) {
        this.profileRepository = profileRepository;
        this.placementPositionService = placementPositionService;
    }

    @Transactional(readOnly = true)
    public List<AdminProfileResponse> getAllProfiles() {
        return profileRepository.findAllByOrderByNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> getCategories(Long id) {
        return findProfile(id).getCategories().stream()
                .sorted(Comparator.comparing(category -> category.getName()))
                .map(category -> new CategoryResponse(
                        category.getId(), category.getName(), category.getDescription()))
                .toList();
    }

    @Transactional
    public AdminProfileResponse create(AdminProfileRequest request) {
        checkUniqueness(request.code(), request.name(), null);
        Profile profile = new Profile(request.code().trim(), request.name().trim(), request.description());
        profile.setActive(false);
        profile.setDisplayOrder(request.displayOrder() == null ? 0 : request.displayOrder());
        profile.setAnnounced(Boolean.TRUE.equals(request.announced()));
        profile.setGenerationGuidelines(normalizeGuidelines(request.generationGuidelines()));
        profile.setAllowedTypes(normalizeAllowedTypes(request.allowedTypes()));
        return toResponse(profileRepository.save(profile));
    }

    @Transactional
    public AdminProfileResponse update(Long id, AdminProfileRequest request) {
        Profile profile = findProfile(id);
        if (Profile.FROZEN_CODES.contains(profile.getCode())
                && !profile.getCode().equals(request.code().trim())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Le code de ce profil ne peut pas être modifié.");
        }
        if (Boolean.FALSE.equals(request.active())) {
            refuseDefaultDeactivation(profile);
        }
        if (Boolean.TRUE.equals(request.active()) && !profile.isActive()) {
            placementPositionService.requireAvailable(profile);
        }
        if (AuthService.DEFAULT_PROFILE_CODE.equals(profile.getCode())) {
            refuseDeveloperDisplaySettingsChange(profile, request);
        }
        checkUniqueness(request.code(), request.name(), id);
        profile.setCode(request.code().trim());
        profile.setName(request.name().trim());
        profile.setDescription(request.description());
        if (request.active() != null) {
            profile.setActive(request.active());
        }
        if (request.displayOrder() != null) {
            profile.setDisplayOrder(request.displayOrder());
        }
        if (request.announced() != null) {
            profile.setAnnounced(request.announced());
        }
        if (request.generationGuidelines() != null) {
            profile.setGenerationGuidelines(normalizeGuidelines(request.generationGuidelines()));
        }
        profile.setAllowedTypes(normalizeAllowedTypes(request.allowedTypes()));
        return toResponse(profileRepository.save(profile));
    }

    @Transactional
    public AdminProfileResponse setActive(Long id, boolean active) {
        Profile profile = findProfile(id);
        if (!active) {
            refuseDefaultDeactivation(profile);
        }
        if (active && !profile.isActive()) {
            placementPositionService.requireAvailable(profile);
        }
        profile.setActive(active);
        return toResponse(profileRepository.save(profile));
    }

    private void refuseDefaultDeactivation(Profile profile) {
        if (AuthService.DEFAULT_PROFILE_CODE.equals(profile.getCode())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Le profil Développeur ne peut pas être désactivé.");
        }
    }

    private void refuseDeveloperDisplaySettingsChange(Profile profile, AdminProfileRequest request) {
        if (request.displayOrder() != null && request.displayOrder() != profile.getDisplayOrder()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "L'ordre d'affichage du profil Développeur n'est pas modifiable.");
        }
        if (request.announced() != null && request.announced() != profile.isAnnounced()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "L'annonce du profil Développeur n'est pas modifiable.");
        }
    }

    private String normalizeGuidelines(String guidelines) {
        if (guidelines == null) {
            return null;
        }
        String trimmed = guidelines.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Set<ChallengeType> normalizeAllowedTypes(Set<ChallengeType> allowedTypes) {
        return allowedTypes == null ? new HashSet<>() : new HashSet<>(allowedTypes);
    }

    private void checkUniqueness(String code, String name, Long id) {
        boolean codeTaken = id == null
                ? profileRepository.existsByCode(code.trim())
                : profileRepository.existsByCodeAndIdNot(code.trim(), id);
        if (codeTaken) {
            throw new ApiException(HttpStatus.CONFLICT, "Un profil avec ce code existe déjà.");
        }
        boolean nameTaken = id == null
                ? profileRepository.existsByName(name.trim())
                : profileRepository.existsByNameAndIdNot(name.trim(), id);
        if (nameTaken) {
            throw new ApiException(HttpStatus.CONFLICT, "Un profil avec ce nom existe déjà.");
        }
    }

    private Profile findProfile(Long id) {
        return profileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Profil introuvable."));
    }

    private AdminProfileResponse toResponse(Profile profile) {
        return new AdminProfileResponse(
                profile.getId(),
                profile.getCode(),
                profile.getName(),
                profile.getDescription(),
                profile.isActive(),
                profile.getAllowedTypes(),
                profile.getDisplayOrder(),
                profile.isAnnounced(),
                profile.getGenerationGuidelines()
        );
    }
}
