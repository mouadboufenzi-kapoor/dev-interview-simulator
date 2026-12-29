package com.interview.simulator.profile.service;

import com.interview.simulator.auth.service.AuthService;
import com.interview.simulator.category.dto.CategoryResponse;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.profile.dto.ProfileStackResponse;
import com.interview.simulator.profile.dto.ProfileTopicsResponse;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.dto.SkillResponse;
import com.interview.simulator.user.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ProfileService {

    private final ProfileRepository profileRepository;
    private final ProfilePlacementPositionRepository profilePlacementPositionRepository;
    private final ChallengeRepository challengeRepository;
    private final ProfileCoverageService profileCoverageService;
    private final boolean multiEnabled;
    private final int minQuestionsPerCell;
    private final int minQuestionsPerStackCell;
    private static final long MIN_QUESTIONS_PER_STACK_TYPE = 6;

    public ProfileService(
            ProfileRepository profileRepository,
            ProfilePlacementPositionRepository profilePlacementPositionRepository,
            ChallengeRepository challengeRepository,
            ProfileCoverageService profileCoverageService,
            @Value("${app.profiles.multi-enabled:false}") boolean multiEnabled,
            @Value("${app.profiles.min-questions-per-cell:20}") int minQuestionsPerCell,
            @Value("${app.profiles.min-questions-per-stack-cell:3}") int minQuestionsPerStackCell) {
        this.profileRepository = profileRepository;
        this.profilePlacementPositionRepository = profilePlacementPositionRepository;
        this.challengeRepository = challengeRepository;
        this.profileCoverageService = profileCoverageService;
        this.multiEnabled = multiEnabled;
        this.minQuestionsPerCell = minQuestionsPerCell;
        this.minQuestionsPerStackCell = minQuestionsPerStackCell;
    }

    @Transactional(readOnly = true)
    public List<ProfileResponse> getActiveProfiles() {
        if (!multiEnabled) {
            return profileRepository.findByCode(AuthService.DEFAULT_PROFILE_CODE)
                    .filter(Profile::isActive)
                    .map(profile -> toResponse(profile, true, List.of()))
                    .map(List::of)
                    .orElseGet(List::of);
        }
        Map<Long, List<ProfilePlacementPosition>> positionsByProfile =
                profilePlacementPositionRepository.findAll().stream()
                        .collect(Collectors.groupingBy(
                                position -> position.getId().getProfileId()));
        List<Profile> active = profileRepository.findByActiveTrueOrderByNameAsc().stream()
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder)
                        .thenComparing(Profile::getName))
                .toList();
        Map<Long, Map<ChallengeType, Long>> typeCounts = active.stream().anyMatch(Profile::isStack)
                ? validatedTypeCounts()
                : Map.of();
        Map<Long, List<ProfileStackResponse>> stacksByParent = active.stream()
                .filter(Profile::isStack)
                .collect(Collectors.groupingBy(Profile::getParentProfileId,
                        Collectors.mapping(stack -> new ProfileStackResponse(
                                stack.getId(),
                                stack.getCode(),
                                stack.getName(),
                                stack.getStackName(),
                                stack.getStackFramework(),
                                isAvailable(stack, positionsByProfile.getOrDefault(stack.getId(), List.of())),
                                stackTypes(stack, typeCounts.getOrDefault(stack.getId(), Map.of()))),
                                Collectors.toList())));
        return active.stream()
                .filter(profile -> !profile.isStack())
                .map(profile -> toResponse(profile,
                        AuthService.DEFAULT_PROFILE_CODE.equals(profile.getCode())
                                || isAvailable(profile, positionsByProfile.getOrDefault(profile.getId(), List.of())),
                        stacksByParent.getOrDefault(profile.getId(), List.of())))
                .filter(response -> response.available() || response.announced())
                .toList();
    }

    @Transactional(readOnly = true)
    public ProfileTopicsResponse getProfileTopics(Long profileId) {
        return getProfileTopics(profileId, null, null);
    }

    @Transactional(readOnly = true)
    public ProfileTopicsResponse getProfileTopics(
            Long profileId, ChallengeType type, DifficultyLevel difficulty) {
        Profile profile = resolveTopicsProfile(profileId);
        Set<Long> shared = sharedWithParent(profile);
        List<String> stackOrder = stackCategoryOrder(profile);
        boolean filtered = type != null || difficulty != null;
        List<CategoryResponse> categories = (filtered
                ? challengeRepository.findValidatedCategoriesByProfileAndFilters(
                        profile.getId(), type, difficulty)
                : challengeRepository.findValidatedCategoriesByProfile(profile.getId())).stream()
                .sorted(Comparator.comparingInt(category -> shared.contains(category.getId())
                        ? Integer.MAX_VALUE
                        : stackOrder.indexOf(category.getName()) < 0
                                ? stackOrder.size()
                                : stackOrder.indexOf(category.getName())))
                .map(category -> new CategoryResponse(
                        category.getId(), category.getName(), category.getDescription()))
                .toList();
        List<SkillResponse> skills = (filtered
                ? challengeRepository.findValidatedSkillsByProfileAndFilters(
                        profile.getId(), type, difficulty)
                : challengeRepository.findValidatedSkillsByProfile(profile.getId())).stream()
                .map(skill -> new SkillResponse(
                        skill.getId(), skill.getName(), skill.getDescription()))
                .toList();
        return new ProfileTopicsResponse(profile.getId(), categories, skills);
    }

    private Map<Long, Map<ChallengeType, Long>> validatedTypeCounts() {
        Map<Long, Map<ChallengeType, Long>> counts = new HashMap<>();
        for (Object[] row : challengeRepository.countValidatedByProfileAndType()) {
            counts.computeIfAbsent((Long) row[0], id -> new EnumMap<>(ChallengeType.class))
                    .put((ChallengeType) row[1], (Long) row[2]);
        }
        return counts;
    }

    private Set<ChallengeType> stackTypes(Profile stack, Map<ChallengeType, Long> counts) {
        Set<ChallengeType> allowed = stack.getAllowedTypes() == null || stack.getAllowedTypes().isEmpty()
                ? EnumSet.allOf(ChallengeType.class)
                : EnumSet.copyOf(stack.getAllowedTypes());
        allowed.removeIf(type -> type != ChallengeType.SITUATIONAL_QCM
                && counts.getOrDefault(type, 0L) < MIN_QUESTIONS_PER_STACK_TYPE);
        return allowed;
    }

    private List<String> stackCategoryOrder(Profile profile) {
        if (!profile.isStack()) {
            return List.of();
        }
        return profilePlacementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(profile.getId())
                .stream()
                .findFirst()
                .map(position -> Arrays.stream(position.getCategories().split(","))
                        .map(String::trim)
                        .toList())
                .orElse(List.of());
    }

    private Set<Long> sharedWithParent(Profile profile) {
        if (!profile.isStack()) {
            return Set.of();
        }
        return profileRepository.findById(profile.getParentProfileId())
                .map(parent -> parent.getCategories().stream()
                        .map(category -> category.getId())
                        .collect(Collectors.toSet()))
                .orElse(Set.of());
    }

    @Transactional(readOnly = true)
    public Profile requireSelectableProfile(Long profileId) {
        Profile profile = profileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Profil non trouvé."));
        if (!profile.isActive() || !isSelectable(profile)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce profil n'est pas disponible.");
        }
        return profile;
    }

    @Transactional(readOnly = true)
    public Profile resolveDashboardProfile(Long profileId, User user) {
        if (profileId != null) {
            return profileRepository.findById(profileId)
                    .orElseThrow(() -> new ResourceNotFoundException("Profil non trouvé."));
        }
        Profile active = user.getActiveProfile();
        if (active != null && active.isActive() && isSelectable(active)) {
            return active;
        }
        return profileRepository.findByCode(AuthService.DEFAULT_PROFILE_CODE)
                .orElseThrow(() -> new ResourceNotFoundException("Profil non trouvé."));
    }

    @Transactional(readOnly = true)
    public Profile resolveLoginProfile(User user) {
        Profile active = user.getActiveProfile();
        if (active != null && active.isActive() && isSelectable(active)) {
            return active;
        }
        return profileRepository.findByCode(AuthService.DEFAULT_PROFILE_CODE)
                .filter(Profile::isActive)
                .orElse(null);
    }

    public ProfileResponse toResponse(Profile profile) {
        return toResponse(profile, true, List.of());
    }

    private boolean isSelectable(Profile profile) {
        if (AuthService.DEFAULT_PROFILE_CODE.equals(profile.getCode())) {
            return true;
        }
        if (!multiEnabled) {
            return false;
        }
        return isAvailable(profile, profilePlacementPositionRepository
                .findByIdProfileIdOrderByIdDisplayOrderAsc(profile.getId()));
    }

    private Profile resolveTopicsProfile(Long profileId) {
        if (multiEnabled) {
            return profileRepository.findById(profileId)
                    .filter(Profile::isActive)
                    .orElseThrow(() -> new ResourceNotFoundException("Profil non trouvé."));
        }
        return profileRepository.findByCode(AuthService.DEFAULT_PROFILE_CODE)
                .filter(Profile::isActive)
                .filter(profile -> profile.getId().equals(profileId))
                .orElseThrow(() -> new ResourceNotFoundException("Profil non trouvé."));
    }

    private ProfileResponse toResponse(Profile profile, boolean available, List<ProfileStackResponse> stacks) {
        return new ProfileResponse(
                profile.getId(),
                profile.getCode(),
                profile.getName(),
                profile.getDescription(),
                profile.getAllowedTypes(),
                available,
                profile.isAnnounced(),
                profile.getDisplayOrder(),
                profile.getParentProfileId(),
                profile.getStackName(),
                profile.getStackFramework(),
                stacks
        );
    }

    private boolean isAvailable(Profile profile, List<ProfilePlacementPosition> positions) {
        if (positions.isEmpty()) {
            return false;
        }
        Map<DifficultyLevel, Map<String, Long>> countsByDifficulty = new EnumMap<>(DifficultyLevel.class);
        for (ProfilePlacementPosition position : positions) {
            Map<String, Long> counts = countsByDifficulty.computeIfAbsent(
                    position.getDifficulty(),
                    difficulty -> profileCoverageService.countByCategory(profile, difficulty));
            long positionTotal = 0;
            for (String rawCategory : position.getCategories().split(",")) {
                String category = rawCategory.trim();
                if (category.isEmpty()) {
                    continue;
                }
                long count = counts.getOrDefault(category, 0L);
                positionTotal += count;
                if (!profile.isStack() && count < minQuestionsPerCell) {
                    return false;
                }
            }
            if (profile.isStack() && positionTotal < minQuestionsPerStackCell) {
                return false;
            }
        }
        return true;
    }
}
