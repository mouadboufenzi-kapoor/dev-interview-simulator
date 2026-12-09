package com.interview.simulator.admin.profile.service;

import com.interview.simulator.admin.profile.dto.PlacementPositionRequest;
import com.interview.simulator.admin.profile.dto.PlacementPositionsRequest;
import com.interview.simulator.admin.profile.dto.PlacementPositionsResponse;
import com.interview.simulator.admin.profile.dto.PlacementPositionsResponse.CategoryCount;
import com.interview.simulator.admin.profile.dto.PlacementPositionsResponse.Position;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileCoverageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminPlacementPositionService {

    private static final String DEVELOPER_CODE = "DEVELOPER";
    private static final int MAX_POSITIONS = 10;
    private static final int STANDARD_POSITIONS = 6;
    private static final int MAX_CATEGORIES_LENGTH = 120;
    private static final String CATEGORY_SEPARATOR = ",";

    private final ProfileRepository profileRepository;
    private final ProfilePlacementPositionRepository placementPositionRepository;
    private final ProfileCoverageService profileCoverageService;
    private final int minQuestionsPerCell;

    public AdminPlacementPositionService(
            ProfileRepository profileRepository,
            ProfilePlacementPositionRepository placementPositionRepository,
            ProfileCoverageService profileCoverageService,
            @Value("${app.profiles.min-questions-per-cell:20}") int minQuestionsPerCell) {
        this.profileRepository = profileRepository;
        this.placementPositionRepository = placementPositionRepository;
        this.profileCoverageService = profileCoverageService;
        this.minQuestionsPerCell = minQuestionsPerCell;
    }

    @Transactional(readOnly = true)
    public PlacementPositionsResponse getPositions(Long profileId) {
        Profile profile = findProfile(profileId);
        return toResponse(profile,
                placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(profileId));
    }

    @Transactional
    public PlacementPositionsResponse replace(Long profileId, PlacementPositionsRequest request) {
        Profile profile = findProfile(profileId);
        List<PreparedPosition> prepared = validate(profile, request.positions());
        List<ProfilePlacementPosition> current = placementPositionRepository
                .findByIdProfileIdOrderByIdDisplayOrderAsc(profileId);
        if (DEVELOPER_CODE.equals(profile.getCode())) {
            if (!sameContent(current, prepared)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Les positions du profil Développeur ne sont pas modifiables.");
            }
            return toResponse(profile, current);
        }
        placementPositionRepository.deleteByIdProfileId(profileId);
        placementPositionRepository.flush();
        List<ProfilePlacementPosition> saved = new ArrayList<>();
        for (int index = 0; index < prepared.size(); index++) {
            PreparedPosition position = prepared.get(index);
            saved.add(new ProfilePlacementPosition(
                    new ProfilePlacementPositionId(profileId, index + 1),
                    position.difficulty(),
                    position.challengeType(),
                    String.join(CATEGORY_SEPARATOR, position.categories())));
        }
        placementPositionRepository.saveAll(saved);
        return toResponse(profile, saved);
    }

    @Transactional(readOnly = true)
    public void requireAvailable(Profile profile) {
        if (DEVELOPER_CODE.equals(profile.getCode())) {
            return;
        }
        List<ProfilePlacementPosition> positions = placementPositionRepository
                .findByIdProfileIdOrderByIdDisplayOrderAsc(profile.getId());
        if (positions.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Activation impossible : aucune position de mini-test n'est définie.");
        }
        List<String> missingCells = missingCells(profile, positions);
        if (!missingCells.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Activation impossible : " + missingCells.size()
                            + " cellule(s) sous le seuil de " + minQuestionsPerCell
                            + " questions validées. " + String.join(" ; ", missingCells));
        }
    }

    private List<PreparedPosition> validate(Profile profile, List<PlacementPositionRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le mini-test doit contenir au moins une position.");
        }
        if (requests.size() > MAX_POSITIONS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le mini-test ne peut pas dépasser 10 positions.");
        }
        Set<String> profileCategories = profile.getCategories().stream()
                .map(Category::getName)
                .collect(Collectors.toSet());
        List<PreparedPosition> prepared = new ArrayList<>();
        for (int index = 0; index < requests.size(); index++) {
            PlacementPositionRequest request = requests.get(index);
            int positionNumber = index + 1;
            if (request == null || request.difficulty() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : la difficulté est obligatoire.");
            }
            if (request.challengeType() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : le type de challenge est obligatoire.");
            }
            if (!Profile.allowsType(profile, request.challengeType())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : le type " + request.challengeType()
                                + " n'est pas autorisé pour ce profil.");
            }
            List<String> categories = normalizeCategories(request.categories(), positionNumber);
            if (categories.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : au moins une catégorie est obligatoire.");
            }
            if (new HashSet<>(categories).size() != categories.size()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : une catégorie est présente plusieurs fois.");
            }
            for (String category : categories) {
                if (!profileCategories.contains(category)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST,
                            "Position " + positionNumber + " : la catégorie « " + category
                                    + " » n'est pas rattachée au profil.");
                }
            }
            if (String.join(CATEGORY_SEPARATOR, categories).length() > MAX_CATEGORIES_LENGTH) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : les catégories dépassent "
                                + MAX_CATEGORIES_LENGTH + " caractères.");
            }
            prepared.add(new PreparedPosition(
                    request.difficulty(), request.challengeType(), categories));
        }
        return prepared;
    }

    private List<String> normalizeCategories(List<String> categories, int positionNumber) {
        List<String> names = new ArrayList<>();
        if (categories == null) {
            return names;
        }
        for (String rawCategory : categories) {
            String name = rawCategory == null ? "" : rawCategory.trim();
            if (name.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : une catégorie ne peut pas être vide.");
            }
            if (name.contains(CATEGORY_SEPARATOR)) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Position " + positionNumber + " : une catégorie ne peut pas contenir de virgule.");
            }
            names.add(name);
        }
        return names;
    }

    private PlacementPositionsResponse toResponse(
            Profile profile, List<ProfilePlacementPosition> positions) {
        Map<DifficultyLevel, Map<String, Long>> counts = new EnumMap<>(DifficultyLevel.class);
        List<Position> positionViews = new ArrayList<>();
        boolean available = !positions.isEmpty();
        boolean multipleCategories = false;
        for (ProfilePlacementPosition position : positions) {
            if (splitCategories(position.getCategories()).size() > 1) {
                multipleCategories = true;
            }
            List<CategoryCount> categoryCounts = new ArrayList<>();
            for (String name : splitCategories(position.getCategories())) {
                long count = countOf(counts, profile, position.getDifficulty(), name);
                boolean missing = count < minQuestionsPerCell;
                if (missing) {
                    available = false;
                }
                categoryCounts.add(new CategoryCount(name, count, minQuestionsPerCell, missing));
            }
            if (categoryCounts.isEmpty()) {
                available = false;
            }
            positionViews.add(new Position(
                    position.getId().getDisplayOrder(),
                    position.getDifficulty(),
                    position.getChallengeType(),
                    categoryCounts));
        }
        return new PlacementPositionsResponse(
                profile.getId(),
                available,
                positions.size(),
                positionViews,
                warnings(positions, multipleCategories));
    }

    private List<String> warnings(
            List<ProfilePlacementPosition> positions, boolean multipleCategories) {
        List<String> warnings = new ArrayList<>();
        if (positions.size() != STANDARD_POSITIONS) {
            warnings.add("Le standard prévoit 6 positions (actuel : " + positions.size() + ").");
        }
        long junior = countDifficulty(positions, DifficultyLevel.JUNIOR);
        long intermediate = countDifficulty(positions, DifficultyLevel.INTERMEDIATE);
        long advanced = countDifficulty(positions, DifficultyLevel.ADVANCED);
        if (junior != 2 || intermediate != 3 || advanced != 1) {
            warnings.add("Le standard prévoit 2 JUNIOR, 3 INTERMEDIATE et 1 ADVANCED.");
        }
        if (multipleCategories) {
            warnings.add("Une position contient plusieurs catégories ; le standard en prévoit une seule.");
        }
        return warnings;
    }

    private List<String> missingCells(Profile profile, List<ProfilePlacementPosition> positions) {
        Map<DifficultyLevel, Map<String, Long>> counts = new EnumMap<>(DifficultyLevel.class);
        List<String> missing = new ArrayList<>();
        for (ProfilePlacementPosition position : positions) {
            for (String name : splitCategories(position.getCategories())) {
                long count = countOf(counts, profile, position.getDifficulty(), name);
                if (count < minQuestionsPerCell) {
                    missing.add("Position " + position.getId().getDisplayOrder()
                            + " (" + position.getDifficulty() + ", " + name + ") : "
                            + count + "/" + minQuestionsPerCell);
                }
            }
        }
        return missing;
    }

    private boolean sameContent(
            List<ProfilePlacementPosition> current, List<PreparedPosition> prepared) {
        if (current.size() != prepared.size()) {
            return false;
        }
        for (int index = 0; index < current.size(); index++) {
            ProfilePlacementPosition existing = current.get(index);
            PreparedPosition candidate = prepared.get(index);
            if (existing.getId().getDisplayOrder() != index + 1) {
                return false;
            }
            if (existing.getDifficulty() != candidate.difficulty()) {
                return false;
            }
            if (existing.getChallengeType() != candidate.challengeType()) {
                return false;
            }
            if (!splitCategories(existing.getCategories()).equals(candidate.categories())) {
                return false;
            }
        }
        return true;
    }

    private long countOf(
            Map<DifficultyLevel, Map<String, Long>> counts,
            Profile profile,
            DifficultyLevel difficulty,
            String category) {
        Map<String, Long> byCategory = counts.computeIfAbsent(difficulty,
                level -> profileCoverageService.countByCategoryIncludingInactive(profile, level));
        return byCategory.getOrDefault(category, 0L);
    }

    private long countDifficulty(List<ProfilePlacementPosition> positions, DifficultyLevel difficulty) {
        return positions.stream().filter(position -> position.getDifficulty() == difficulty).count();
    }

    private List<String> splitCategories(String categories) {
        List<String> names = new ArrayList<>();
        if (categories == null) {
            return names;
        }
        for (String rawCategory : categories.split(CATEGORY_SEPARATOR, -1)) {
            String name = rawCategory.trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    private Profile findProfile(Long profileId) {
        return profileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Profil introuvable."));
    }

    private record PreparedPosition(
            DifficultyLevel difficulty,
            ChallengeType challengeType,
            List<String> categories) {}
}
