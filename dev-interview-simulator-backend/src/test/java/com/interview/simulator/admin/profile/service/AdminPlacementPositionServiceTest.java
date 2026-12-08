package com.interview.simulator.admin.profile.service;

import com.interview.simulator.admin.profile.dto.PlacementPositionRequest;
import com.interview.simulator.admin.profile.dto.PlacementPositionsRequest;
import com.interview.simulator.admin.profile.dto.PlacementPositionsResponse;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileCoverageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminPlacementPositionServiceTest {

    @Mock private ProfileRepository profileRepository;
    @Mock private ProfilePlacementPositionRepository placementPositionRepository;
    @Mock private ProfileCoverageService profileCoverageService;

    @Test
    void getPositionsOfAnInactiveProfileReturnsCoverageCounts() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        profile.setActive(false);
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of(position(5L, 1, DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java")));
        when(profileCoverageService.countByCategoryIncludingInactive(profile, DifficultyLevel.JUNIOR))
                .thenReturn(Map.of("Java", 20L));

        PlacementPositionsResponse response = service().getPositions(5L);

        assertTrue(response.available());
        assertEquals(20L, response.positions().get(0).categories().get(0).count());
        assertEquals(20L, response.positions().get(0).categories().get(0).required());
        assertFalse(response.positions().get(0).categories().get(0).missing());
    }

    @Test
    void getPositionsMarksCellsUnderTheThreshold() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of(position(5L, 1, DifficultyLevel.ADVANCED,
                        ChallengeType.SITUATIONAL_QCM, "Java")));
        when(profileCoverageService.countByCategoryIncludingInactive(profile, DifficultyLevel.ADVANCED))
                .thenReturn(Map.of("Java", 4L));

        PlacementPositionsResponse response = service().getPositions(5L);

        assertFalse(response.available());
        assertTrue(response.positions().get(0).categories().get(0).missing());
        assertEquals(4L, response.positions().get(0).categories().get(0).count());
    }

    @Test
    void replaceDeletesThenRenumbersEveryPosition() {
        Profile profile = profile(5L, "TEST", Set.of("Java", "Spring Boot"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of());

        PlacementPositionsResponse response = service().replace(5L,
                request(List.of(
                        positionRequest(DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
                        positionRequest(DifficultyLevel.INTERMEDIATE, ChallengeType.CODE_REVIEW, "Spring Boot"))));

        verify(placementPositionRepository).deleteByIdProfileId(5L);
        verify(placementPositionRepository).flush();
        verify(placementPositionRepository).saveAll(org.mockito.ArgumentMatchers
                .<List<ProfilePlacementPosition>>argThat(saved -> {
                    List<ProfilePlacementPosition> entities = new ArrayList<>(saved);
                    return entities.size() == 2
                            && entities.get(0).getId().getDisplayOrder() == 1
                            && entities.get(0).getCategories().equals("Java")
                            && entities.get(1).getId().getDisplayOrder() == 2
                            && entities.get(1).getCategories().equals("Spring Boot");
                }));
        assertEquals(2, response.positionCount());
    }

    @Test
    void replaceRefusesACategoryThatIsNotAttachedToTheProfile() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Kubernetes")))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("Kubernetes"));
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
        verify(placementPositionRepository, never()).saveAll(any());
    }

    @Test
    void replaceRefusesACategoryContainingAComma() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java,Spring Boot")))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("virgule"));
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void replaceRefusesADuplicatedCategory() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java", "Java")))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void replaceRefusesATypeThatIsNotAllowedForTheProfile() {
        Profile profile = profile(5L, "TEST", Set.of("Java"),
                Set.of(ChallengeType.SITUATIONAL_QCM));
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.CODE_REVIEW, "Java")))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("CODE_REVIEW"));
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void replaceRefusesMoreThanTenPositions() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        List<PlacementPositionRequest> positions = new ArrayList<>();
        for (int index = 0; index < 11; index++) {
            positions.add(positionRequest(DifficultyLevel.JUNIOR,
                    ChallengeType.SITUATIONAL_QCM, "Java"));
        }

        ApiException exception = assertThrows(ApiException.class,
                () -> service().replace(5L, request(positions)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void replaceRefusesAnEmptyPositionList() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class,
                () -> service().replace(5L, request(List.of())));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void replaceRefusesACsvLongerThanTheColumn() {
        String first = "A".repeat(60);
        String second = "B".repeat(60);
        Profile profile = profile(5L, "TEST", Set.of(first, second), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, first, second)))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("120"));
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void developerIdenticalPositionsAreAcceptedWithoutWriting() {
        Profile developer = profile(1L, "DEVELOPER", Set.of("Java"), Set.of());
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(1L))
                .thenReturn(List.of(position(1L, 1, DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java")));

        PlacementPositionsResponse response = service().replace(1L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java"))));

        assertEquals(1, response.positionCount());
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
        verify(placementPositionRepository, never()).saveAll(any());
    }

    @Test
    void developerChangedPositionsAreRefused() {
        Profile developer = profile(1L, "DEVELOPER", Set.of("Java", "Spring Boot"), Set.of());
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(1L))
                .thenReturn(List.of(position(1L, 1, DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java")));

        ApiException exception = assertThrows(ApiException.class, () -> service().replace(1L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Spring Boot")))));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(placementPositionRepository, never()).deleteByIdProfileId(anyLong());
    }

    @Test
    void writeFailureIsPropagatedAfterTheDelete() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of());
        when(placementPositionRepository.saveAll(any())).thenThrow(new IllegalStateException("boom"));

        assertThrows(IllegalStateException.class, () -> service().replace(5L,
                request(List.of(positionRequest(DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Java")))));

        verify(placementPositionRepository).deleteByIdProfileId(5L);
    }

    @Test
    void requireAvailableRefusesMissingCellsWithReadableLocations() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        profile.setActive(false);
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of(
                        position(5L, 1, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
                        position(5L, 2, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
                        position(5L, 3, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, "Java"),
                        position(5L, 4, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, "Java"),
                        position(5L, 5, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, "Java"),
                        position(5L, 6, DifficultyLevel.ADVANCED, ChallengeType.SITUATIONAL_QCM, "Java")));
        when(profileCoverageService.countByCategoryIncludingInactive(profile, DifficultyLevel.JUNIOR))
                .thenReturn(Map.of("Java", 20L));
        when(profileCoverageService.countByCategoryIncludingInactive(profile, DifficultyLevel.INTERMEDIATE))
                .thenReturn(Map.of("Java", 20L));
        when(profileCoverageService.countByCategoryIncludingInactive(profile, DifficultyLevel.ADVANCED))
                .thenReturn(Map.of("Java", 9L));

        ApiException exception = assertThrows(ApiException.class,
                () -> service().requireAvailable(profile));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Position 6 (ADVANCED, Java) : 9/20"));
    }

    @Test
    void requireAvailableRefusesAProfileWithoutPositions() {
        Profile profile = profile(5L, "TEST", Set.of("Java"), Set.of());
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of());

        ApiException exception = assertThrows(ApiException.class,
                () -> service().requireAvailable(profile));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("aucune position"));
    }

    @Test
    void requireAvailableSkipsTheDeveloperProfile() {
        Profile developer = profile(1L, "DEVELOPER", Set.of("Java"), Set.of());

        service().requireAvailable(developer);

        verify(placementPositionRepository, never()).findByIdProfileIdOrderByIdDisplayOrderAsc(anyLong());
    }

    private AdminPlacementPositionService service() {
        return new AdminPlacementPositionService(
                profileRepository, placementPositionRepository, profileCoverageService, 20);
    }

    private PlacementPositionsRequest request(List<PlacementPositionRequest> positions) {
        return new PlacementPositionsRequest(positions);
    }

    private PlacementPositionRequest positionRequest(
            DifficultyLevel difficulty, ChallengeType type, String... categories) {
        return new PlacementPositionRequest(difficulty, type, List.of(categories));
    }

    private Profile profile(Long id, String code, Set<String> categoryNames, Set<ChallengeType> allowedTypes) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setActive(true);
        profile.setAllowedTypes(allowedTypes);
        Set<Category> categories = new java.util.HashSet<>();
        long categoryId = 1;
        for (String name : categoryNames) {
            Category category = new Category(name, null);
            ReflectionTestUtils.setField(category, "id", categoryId++);
            categories.add(category);
        }
        profile.setCategories(categories);
        return profile;
    }

    private ProfilePlacementPosition position(
            Long profileId, int order, DifficultyLevel difficulty,
            ChallengeType type, String categories) {
        return new ProfilePlacementPosition(
                new ProfilePlacementPositionId(profileId, order), difficulty, type, categories);
    }
}
