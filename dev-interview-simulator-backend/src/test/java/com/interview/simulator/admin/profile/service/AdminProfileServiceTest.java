package com.interview.simulator.admin.profile.service;

import com.interview.simulator.admin.profile.dto.AdminProfileRequest;
import com.interview.simulator.admin.profile.dto.AdminProfileResponse;
import com.interview.simulator.category.dto.CategoryResponse;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminProfileServiceTest {

    @Mock private ProfileRepository profileRepository;
    @Mock private AdminPlacementPositionService placementPositionService;

    @Test
    void patchDeactivationOfDeveloperIsRefused() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service().setActive(1L, false));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Le profil Développeur ne peut pas être désactivé.", exception.getMessage());
        assertTrue(developer.isActive());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void patchDeactivationOfAnotherProfileIsAccepted() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().setActive(2L, false);

        assertFalse(response.active());
        verify(profileRepository).save(data);
    }

    @Test
    void patchActivationOfDeveloperAlreadyActiveIsAccepted() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().setActive(1L, true);

        assertTrue(response.active());
        verify(profileRepository).save(developer);
    }

    @Test
    void putDeactivationOfDeveloperIsRefused() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service().update(1L, request("DEVELOPER", "Développeur", false)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(developer.isActive());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void putDeactivationOfAnotherProfileIsAccepted() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(
                2L,
                request("DATA_PLUS", "Data plus", false));

        assertFalse(response.active());
        assertEquals("DATA_PLUS", response.code());
    }

    @Test
    void putWithoutActiveChangeKeepsDeveloperActive() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(1L, request("DEVELOPER", "Développeur", null));

        assertTrue(response.active());
    }

    @Test
    void putCodeChangeOfDeveloperIsRefused() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service().update(1L, request("BACKEND", "Développeur", null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Le code de ce profil ne peut pas être modifié.", exception.getMessage());
        assertEquals("DEVELOPER", developer.getCode());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void putSameCodeWithSurroundingSpacesIsAccepted() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(
                1L,
                request(" DEVELOPER ", "Développeur", null));

        assertEquals("DEVELOPER", response.code());
        assertTrue(response.active());
    }

    @Test
    void putCodeChangeOfAnotherProfileIsAccepted() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(2L, request("DATA_PLUS", "Data", null));

        assertEquals("DATA_PLUS", response.code());
    }

    @Test
    void putCodeChangeOfDevopsCloudIsRefusedWithTheSameMessage() {
        Profile devops = profile(3L, "DEVOPS_CLOUD", "DevOps & Cloud");
        when(profileRepository.findById(3L)).thenReturn(Optional.of(devops));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> service().update(3L, request("DEVOPS", "DevOps & Cloud", null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Le code de ce profil ne peut pas être modifié.", exception.getMessage());
        assertEquals("DEVOPS_CLOUD", devops.getCode());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void patchDeactivationOfDevopsCloudIsAccepted() {
        Profile devops = profile(3L, "DEVOPS_CLOUD", "DevOps & Cloud");
        when(profileRepository.findById(3L)).thenReturn(Optional.of(devops));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().setActive(3L, false);

        assertFalse(response.active());
        verify(profileRepository).save(devops);
    }

    @Test
    void putKeepsGenerationGuidelines() {
        Profile devops = profile(2L, "DEVOPS_CLOUD", "DevOps & Cloud");
        devops.setGenerationGuidelines("Consigne conservée.");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(devops));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service().update(2L, request("DEVOPS_CLOUD", "DevOps & Cloud", null));

        assertEquals("Consigne conservée.", devops.getGenerationGuidelines());
    }

    @Test
    void putKeepsCategories() {
        Profile devops = profile(2L, "DEVOPS_CLOUD", "DevOps & Cloud");
        devops.setCategories(Set.of(category(1L, "Docker")));
        when(profileRepository.findById(2L)).thenReturn(Optional.of(devops));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service().update(2L, request("DEVOPS_CLOUD", "DevOps & Cloud", null));

        assertEquals(1, devops.getCategories().size());
        assertEquals("Docker", devops.getCategories().iterator().next().getName());
    }

    @Test
    void getCategoriesReturnsTheProfileCategoriesSortedByName() {
        Profile devops = profile(2L, "DEVOPS_CLOUD", "DevOps & Cloud");
        devops.setCategories(Set.of(category(2L, "Kubernetes"), category(1L, "Docker")));
        when(profileRepository.findById(2L)).thenReturn(Optional.of(devops));

        List<CategoryResponse> categories = service().getCategories(2L);

        assertEquals(
                List.of("Docker", "Kubernetes"),
                categories.stream().map(CategoryResponse::name).toList());
    }

    @Test
    void getCategoriesOfAnUnknownProfileFails() {
        when(profileRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service().getCategories(99L));
    }

    @Test
    void createStoresDisplaySettingsAndGuidelines() {
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().create(
                request("DATA", "Data", null, 3, true, "  Consigne  "));

        assertEquals(3, response.displayOrder());
        assertTrue(response.announced());
        assertEquals("Consigne", response.generationGuidelines());
    }

    @Test
    void putUpdatesDisplaySettingsAndGuidelines() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(
                2L, request("DATA", "Data", null, 4, true, "  Nouvelle consigne  "));

        assertEquals(4, response.displayOrder());
        assertTrue(response.announced());
        assertEquals("Nouvelle consigne", response.generationGuidelines());
    }

    @Test
    void putNullDisplaySettingsKeepsExistingValues() {
        Profile data = profile(2L, "DATA", "Data");
        data.setDisplayOrder(7);
        data.setAnnounced(true);
        data.setGenerationGuidelines("Ancienne");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(
                2L, request("DATA", "Data", null, null, null, null));

        assertEquals(7, response.displayOrder());
        assertTrue(response.announced());
        assertEquals("Ancienne", response.generationGuidelines());
    }

    @Test
    void putBlankGuidelinesClearsThem() {
        Profile data = profile(2L, "DATA", "Data");
        data.setGenerationGuidelines("Ancienne");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(
                2L, request("DATA", "Data", null, null, null, "   "));

        assertNull(response.generationGuidelines());
    }

    @Test
    void putDeveloperAcceptsUnchangedDisplaySettingsAndEditableGuidelines() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        developer.setDisplayOrder(0);
        developer.setAnnounced(false);
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(1L,
                request("DEVELOPER", "Développeur", null, 0, false, "Consigne développeur"));

        assertEquals(0, response.displayOrder());
        assertFalse(response.announced());
        assertEquals("Consigne développeur", response.generationGuidelines());
    }

    @Test
    void putDeveloperDisplayOrderChangeIsRefused() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ApiException exception = assertThrows(ApiException.class,
                () -> service().update(1L,
                        request("DEVELOPER", "Développeur", null, 5, null, null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("L'ordre d'affichage du profil Développeur n'est pas modifiable.",
                exception.getMessage());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void putDeveloperAnnouncedChangeIsRefused() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur");
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));

        ApiException exception = assertThrows(ApiException.class,
                () -> service().update(1L,
                        request("DEVELOPER", "Développeur", null, null, true, null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("L'annonce du profil Développeur n'est pas modifiable.",
                exception.getMessage());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    private AdminProfileService service() {
        return new AdminProfileService(profileRepository, placementPositionService);
    }

    @Test
    void createAlwaysCreatesAnInactiveProfile() {
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().create(request("DATA", "Data", true));

        assertFalse(response.active());
    }

    @Test
    void patchActivationOfAnUnavailableProfileIsRefusedWithMissingCells() {
        Profile data = profile(2L, "DATA", "Data");
        data.setActive(false);
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        doThrow(new ApiException(HttpStatus.CONFLICT,
                "Activation impossible : Position 6 (ADVANCED, Java) : 9/20"))
                .when(placementPositionService).requireAvailable(data);

        ApiException exception = assertThrows(ApiException.class,
                () -> service().setActive(2L, true));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Position 6 (ADVANCED, Java) : 9/20"));
        assertFalse(data.isActive());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void patchActivationOfAnAvailableProfileIsAccepted() {
        Profile data = profile(2L, "DATA", "Data");
        data.setActive(false);
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().setActive(2L, true);

        assertTrue(response.active());
        verify(placementPositionService).requireAvailable(data);
    }

    @Test
    void patchActivationOfAnAlreadyActiveProfileSkipsAvailability() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service().setActive(2L, true);

        verify(placementPositionService, never()).requireAvailable(any(Profile.class));
    }

    @Test
    void patchDeactivationSkipsAvailability() {
        Profile data = profile(2L, "DATA", "Data");
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service().setActive(2L, false);

        verify(placementPositionService, never()).requireAvailable(any(Profile.class));
    }

    @Test
    void putActivationOfAnInactiveProfileIsRefusedWhenUnavailable() {
        Profile data = profile(2L, "DATA", "Data");
        data.setActive(false);
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        doThrow(new ApiException(HttpStatus.CONFLICT,
                "Activation impossible : Position 1 (JUNIOR, Java) : 0/20"))
                .when(placementPositionService).requireAvailable(data);

        ApiException exception = assertThrows(ApiException.class, () -> service().update(
                2L, request("DATA", "Data", true)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertFalse(data.isActive());
        verify(profileRepository, never()).save(any(Profile.class));
    }

    @Test
    void putWithoutActivationSkipsAvailability() {
        Profile data = profile(2L, "DATA", "Data");
        data.setActive(false);
        when(profileRepository.findById(2L)).thenReturn(Optional.of(data));
        when(profileRepository.save(any(Profile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminProfileResponse response = service().update(2L, request("DATA", "Data", null));

        assertFalse(response.active());
        verify(placementPositionService, never()).requireAvailable(any(Profile.class));
    }

    private AdminProfileRequest request(String code, String name, Boolean active) {
        return request(code, name, active, null, null, null);
    }

    private AdminProfileRequest request(
            String code, String name, Boolean active,
            Integer displayOrder, Boolean announced, String generationGuidelines) {
        return new AdminProfileRequest(
                code, name, null, active, Set.of(), displayOrder, announced, generationGuidelines);
    }

    private Category category(Long id, String name) {
        Category category = new Category(name, null);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private Profile profile(Long id, String code, String name) {
        Profile profile = new Profile(code, name, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setActive(true);
        return profile;
    }
}
