package com.interview.simulator.admin.category.service;

import com.interview.simulator.admin.category.dto.AdminCategoryRequest;
import com.interview.simulator.admin.category.dto.AdminCategoryResponse;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminCategoryService {

    private static final int MAX_NAME_LENGTH = 80;
    private static final String CATEGORY_SEPARATOR = ",";
    private static final String WHITESPACE_PATTERN = "\\s+";
    private static final String SINGLE_SPACE = " ";

    private final CategoryRepository categoryRepository;
    private final ProfileRepository profileRepository;
    private final ChallengeRepository challengeRepository;
    private final ProfilePlacementPositionRepository placementPositionRepository;

    public AdminCategoryService(
            CategoryRepository categoryRepository,
            ProfileRepository profileRepository,
            ChallengeRepository challengeRepository,
            ProfilePlacementPositionRepository placementPositionRepository) {
        this.categoryRepository = categoryRepository;
        this.profileRepository = profileRepository;
        this.challengeRepository = challengeRepository;
        this.placementPositionRepository = placementPositionRepository;
    }

    @Transactional(readOnly = true)
    public List<AdminCategoryResponse> getAllCategories() {
        Map<String, Long> placementCounts = countPlacementPositions(placementPositionRepository.findAll());
        Map<Long, List<Long>> profileIdsByCategory = profileIdsByCategory();
        return categoryRepository.findAllByOrderByNameAsc().stream()
                .map(category -> toResponse(
                        category,
                        challengeRepository.countByCategoryId(category.getId()),
                        placementCounts.getOrDefault(category.getName(), 0L),
                        profileIdsByCategory))
                .toList();
    }

    @Transactional
    public AdminCategoryResponse create(AdminCategoryRequest request) {
        String name = normalizeName(request.name());
        checkUniqueness(name, null);
        Category category = categoryRepository.save(
                new Category(name, normalizeDescription(request.description())));
        if (request.profileIds() != null) {
            applyProfiles(category, request.profileIds());
        }
        return toResponse(category, 0L, 0L, profileIdsByCategory());
    }

    @Transactional
    public AdminCategoryResponse update(Long id, AdminCategoryRequest request) {
        Category category = findCategory(id);
        String name = normalizeName(request.name());
        checkUniqueness(name, id);
        if (!name.equals(category.getName())) {
            renamePlacementReferences(category.getName(), name);
        }
        category.setName(name);
        if (request.description() != null) {
            category.setDescription(normalizeDescription(request.description()));
        }
        if (request.profileIds() != null) {
            applyProfiles(category, request.profileIds());
        }
        Map<String, Long> placementCounts = countPlacementPositions(placementPositionRepository.findAll());
        return toResponse(
                category,
                challengeRepository.countByCategoryId(id),
                placementCounts.getOrDefault(name, 0L),
                profileIdsByCategory());
    }

    @Transactional
    public void delete(Long id) {
        Category category = findCategory(id);
        long challengeCount = challengeRepository.countByCategoryId(id);
        long placementCount = countPlacementPositions(placementPositionRepository.findAll())
                .getOrDefault(category.getName(), 0L);
        if (challengeCount > 0 || placementCount > 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Cette catégorie est utilisée par " + challengeCount + " question(s) et "
                            + placementCount + " position(s) de placement.");
        }
        for (Profile profile : profileRepository.findAll()) {
            profile.getCategories().remove(category);
        }
        categoryRepository.delete(category);
    }

    private String normalizeName(String rawName) {
        String name = rawName == null
                ? ""
                : rawName.trim().replaceAll(WHITESPACE_PATTERN, SINGLE_SPACE);
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom de la catégorie est obligatoire.");
        }
        if (name.contains(CATEGORY_SEPARATOR)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Le nom de la catégorie ne peut pas contenir de virgule.");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Le nom de la catégorie ne peut pas dépasser " + MAX_NAME_LENGTH + " caractères.");
        }
        return name;
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void checkUniqueness(String name, Long id) {
        boolean taken = id == null
                ? categoryRepository.existsByNameIgnoreCase(name)
                : categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id);
        if (taken) {
            throw new ApiException(HttpStatus.CONFLICT, "Une catégorie avec ce nom existe déjà.");
        }
    }

    private void applyProfiles(Category category, Set<Long> profileIds) {
        List<Profile> profiles = profileRepository.findAll();
        Set<Long> knownIds = profiles.stream().map(Profile::getId).collect(Collectors.toSet());
        if (!knownIds.containsAll(profileIds)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Profil(s) introuvable(s).");
        }
        for (Profile profile : profiles) {
            if (profileIds.contains(profile.getId())) {
                profile.getCategories().add(category);
            } else {
                profile.getCategories().remove(category);
            }
        }
    }

    private void renamePlacementReferences(String oldName, String newName) {
        for (ProfilePlacementPosition position : placementPositionRepository.findAll()) {
            String rewritten = replaceToken(position.getCategories(), oldName, newName);
            if (!rewritten.equals(position.getCategories())) {
                position.setCategories(rewritten);
            }
        }
    }

    private String replaceToken(String categories, String oldName, String newName) {
        return Arrays.stream(categories.split(CATEGORY_SEPARATOR, -1))
                .map(token -> replaceTokenPart(token, oldName, newName))
                .collect(Collectors.joining(CATEGORY_SEPARATOR));
    }

    private String replaceTokenPart(String token, String oldName, String newName) {
        int start = 0;
        while (start < token.length() && Character.isWhitespace(token.charAt(start))) {
            start++;
        }
        int end = token.length();
        while (end > start && Character.isWhitespace(token.charAt(end - 1))) {
            end--;
        }
        if (!token.substring(start, end).equals(oldName)) {
            return token;
        }
        return token.substring(0, start) + newName + token.substring(end);
    }

    private Map<String, Long> countPlacementPositions(List<ProfilePlacementPosition> positions) {
        Map<String, Long> counts = new HashMap<>();
        for (ProfilePlacementPosition position : positions) {
            Set<String> names = Arrays.stream(position.getCategories().split(CATEGORY_SEPARATOR))
                    .map(String::trim)
                    .filter(name -> !name.isEmpty())
                    .collect(Collectors.toCollection(HashSet::new));
            for (String name : names) {
                counts.merge(name, 1L, Long::sum);
            }
        }
        return counts;
    }

    private Map<Long, List<Long>> profileIdsByCategory() {
        Map<Long, List<Long>> profileIds = new HashMap<>();
        for (Object[] row : profileRepository.findProfileCategoryPairs()) {
            Long profileId = ((Number) row[0]).longValue();
            Long categoryId = ((Number) row[1]).longValue();
            profileIds.computeIfAbsent(categoryId, key -> new ArrayList<>()).add(profileId);
        }
        profileIds.values().forEach(ids -> ids.sort(Comparator.naturalOrder()));
        return profileIds;
    }

    private AdminCategoryResponse toResponse(
            Category category,
            long challengeCount,
            long placementCount,
            Map<Long, List<Long>> profileIdsByCategory) {
        return new AdminCategoryResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                profileIdsByCategory.getOrDefault(category.getId(), List.of()),
                challengeCount,
                placementCount);
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Catégorie introuvable."));
    }
}
