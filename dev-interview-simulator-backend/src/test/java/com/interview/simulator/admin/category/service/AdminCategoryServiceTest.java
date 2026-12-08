package com.interview.simulator.admin.category.service;

import com.interview.simulator.admin.category.dto.AdminCategoryRequest;
import com.interview.simulator.admin.category.dto.AdminCategoryResponse;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminCategoryServiceTest {

    @Mock private CategoryRepository categoryRepository;
    @Mock private ProfileRepository profileRepository;
    @Mock private ChallengeRepository challengeRepository;
    @Mock private ProfilePlacementPositionRepository placementPositionRepository;

    @Test
    void createTrimsAndCompactsTheName() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminCategoryResponse response = service().create(
                new AdminCategoryRequest("  Java   2   Spring  ", "  Description  ", null));

        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository).save(captor.capture());
        assertEquals("Java 2 Spring", captor.getValue().getName());
        assertEquals("Description", captor.getValue().getDescription());
        assertEquals("Java 2 Spring", response.name());
    }

    @Test
    void createRejectsACommaInTheName() {
        ApiException exception = assertThrows(ApiException.class,
                () -> service().create(new AdminCategoryRequest("Java,Spring", null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Le nom de la catégorie ne peut pas contenir de virgule.", exception.getMessage());
        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void createRejectsACaseInsensitiveDuplicate() {
        when(categoryRepository.existsByNameIgnoreCase("Java")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service().create(new AdminCategoryRequest("Java", null, null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Une catégorie avec ce nom existe déjà.", exception.getMessage());
    }

    @Test
    void updateAcceptsACaseChange() {
        Category category = category(1L, "java");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Java", 1L)).thenReturn(false);
        ProfilePlacementPosition position = position(
                " java , Spring Boot ");
        when(placementPositionRepository.findAll()).thenReturn(List.of(position));

        AdminCategoryResponse response = service().update(1L,
                new AdminCategoryRequest("Java", null, null));

        assertEquals("Java", category.getName());
        assertEquals(" Java , Spring Boot ", position.getCategories());
        assertEquals("Java", response.name());
        assertTrue(response.profileIds().isEmpty());
    }

    @Test
    void renameOnlyReplacesExactTokens() {
        Category category = category(1L, "Java");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Java Core", 1L)).thenReturn(false);
        ProfilePlacementPosition position = position("Java 2 Spring,Java");
        when(placementPositionRepository.findAll()).thenReturn(List.of(position));

        service().update(1L, new AdminCategoryRequest("Java Core", null, null));

        assertEquals("Java 2 Spring,Java Core", position.getCategories());
    }

    @Test
    void updateRejectsACaseInsensitiveDuplicate() {
        Category category = category(1L, "Java");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Spring Boot", 1L)).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service().update(1L,
                        new AdminCategoryRequest("Spring Boot", null, null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
    }

    @Test
    void updateAppliesAndRemovesProfileAssociations() {
        Category category = category(1L, "Java");
        Profile kept = profile(2L, "DATA");
        Profile removed = profile(3L, "QA");
        removed.getCategories().add(category);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Java", 1L)).thenReturn(false);
        when(profileRepository.findAll()).thenReturn(List.of(kept, removed));
        when(profileRepository.findProfileCategoryPairs())
                .thenReturn(List.<Object[]>of(new Object[]{2L, 1L}));

        AdminCategoryResponse response = service().update(1L,
                new AdminCategoryRequest("Java", null, Set.of(2L)));

        assertTrue(kept.getCategories().contains(category));
        assertFalse(removed.getCategories().contains(category));
        assertEquals(List.of(2L), response.profileIds());
    }

    @Test
    void deleteIsRefusedWhenQuestionsUseTheCategory() {
        Category category = category(1L, "Java");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(challengeRepository.countByCategoryId(1L)).thenReturn(3L);

        ApiException exception = assertThrows(ApiException.class,
                () -> service().delete(1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("3 question(s)"));
        verify(categoryRepository, never()).delete(any(Category.class));
    }

    @Test
    void deleteIsRefusedWhenAPlacementUsesTheCategory() {
        Category category = category(1L, "Java 2 Spring");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(placementPositionRepository.findAll())
                .thenReturn(List.of(position("Java 2 Spring,Java")));

        ApiException exception = assertThrows(ApiException.class,
                () -> service().delete(1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("1 position(s)"));
        verify(categoryRepository, never()).delete(any(Category.class));
    }

    @Test
    void deleteRemovesAnUnusedCategoryAndItsProfileAssociations() {
        Category category = category(1L, "Libre");
        Profile profile = profile(2L, "DATA");
        profile.getCategories().add(category);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(profileRepository.findAll()).thenReturn(List.of(profile));

        service().delete(1L);

        assertFalse(profile.getCategories().contains(category));
        verify(categoryRepository).delete(category);
    }

    @Test
    void getAllReturnsSharedProfilesAndUsageCounters() {
        Category java = category(1L, "Java");
        Category docker = category(2L, "Docker");
        when(categoryRepository.findAllByOrderByNameAsc()).thenReturn(List.of(docker, java));
        when(profileRepository.findProfileCategoryPairs()).thenReturn(List.<Object[]>of(
                new Object[]{1L, 1L},
                new Object[]{2L, 1L},
                new Object[]{1L, 2L}));
        when(challengeRepository.countByCategoryId(1L)).thenReturn(2L);
        when(challengeRepository.countByCategoryId(2L)).thenReturn(0L);
        when(placementPositionRepository.findAll()).thenReturn(List.of(
                position("Java, Docker"),
                position("Java")));

        List<AdminCategoryResponse> response = service().getAllCategories();

        AdminCategoryResponse dockerResponse = response.get(0);
        AdminCategoryResponse javaResponse = response.get(1);
        assertEquals(List.of(1L), dockerResponse.profileIds());
        assertEquals(0L, dockerResponse.challengeCount());
        assertEquals(1L, dockerResponse.placementCount());
        assertEquals(List.of(1L, 2L), javaResponse.profileIds());
        assertEquals(2L, javaResponse.challengeCount());
        assertEquals(2L, javaResponse.placementCount());
    }

    private AdminCategoryService service() {
        return new AdminCategoryService(
                categoryRepository, profileRepository, challengeRepository, placementPositionRepository);
    }

    private Category category(Long id, String name) {
        Category category = new Category(name, null);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private Profile profile(Long id, String code) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }

    private ProfilePlacementPosition position(String categories) {
        return new ProfilePlacementPosition(
                new ProfilePlacementPositionId(1L, 1),
                DifficultyLevel.JUNIOR,
                ChallengeType.SITUATIONAL_QCM,
                categories);
    }
}
