package com.interview.simulator.admin.config.service;

import com.interview.simulator.admin.config.dto.ConfigDocument;
import com.interview.simulator.admin.config.dto.ConfigDocument.CategoryEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.PositionEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.ProfileEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.SkillEntry;
import com.interview.simulator.admin.config.dto.ConfigImportReport;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import com.interview.simulator.skill.repository.SkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminConfigServiceTest {

    @Mock private ProfileRepository profileRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private SkillRepository skillRepository;
    @Mock private ProfilePlacementPositionRepository placementPositionRepository;
    @Mock private TransactionTemplate transactionTemplate;

    @BeforeEach
    void stubTransactions() {
        lenient().when(transactionTemplate.execute(
                        ArgumentMatchers.<TransactionCallback<Object>>any()))
                .thenAnswer(invocation -> {
                    TransactionCallback<?> callback = invocation.getArgument(0);
                    return callback.doInTransaction(null);
                });
        lenient().doAnswer(invocation -> {
            Consumer<?> consumer = invocation.getArgument(0);
            consumer.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void exportRefusesTheDeveloperProfile() {
        ApiException exception = assertThrows(ApiException.class,
                () -> service().export("DEVELOPER"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("DEVELOPER"));
        verifyNoInteractions(profileRepository);
    }

    @Test
    void exportRequiresAtLeastOneProfileCode() {
        ApiException missing = assertThrows(ApiException.class, () -> service().export(null));
        ApiException blank = assertThrows(ApiException.class, () -> service().export(" , "));

        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, blank.getStatus());
        assertTrue(missing.getMessage().contains("profileCodes"));
    }

    @Test
    void exportRefusesAnUnknownProfile() {
        when(profileRepository.findByCodeIn(Set.of("UNKNOWN"))).thenReturn(Set.of());

        ApiException exception = assertThrows(ApiException.class,
                () -> service().export("UNKNOWN"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("UNKNOWN"));
    }

    @Test
    void exportMapsCategoriesSkillsTypesAndPositions() {
        Profile profile = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", false,
                Set.of("Docker", "Kubernetes"));
        profile.setAllowedTypes(Set.of(ChallengeType.SITUATIONAL_QCM, ChallengeType.CODE_REVIEW));
        profile.setDisplayOrder(1);
        profile.setAnnounced(true);
        profile.setGenerationGuidelines("Consignes");
        when(profileRepository.findByCodeIn(Set.of("DEVOPS_CLOUD"))).thenReturn(Set.of(profile));
        when(skillRepository.findDistinctByProfileIds(List.of(10L)))
                .thenReturn(List.of(skill(1L, "Fundamentals")));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(10L))
                .thenReturn(List.of(
                        position(10L, 1, DifficultyLevel.JUNIOR,
                                ChallengeType.SITUATIONAL_QCM, "Docker"),
                        position(10L, 2, DifficultyLevel.ADVANCED,
                                ChallengeType.CODE_REVIEW, "Docker,Kubernetes")));

        ConfigDocument document = service().export("DEVOPS_CLOUD");

        assertEquals(1, document.version());
        assertEquals(2, document.categories().size());
        assertEquals(1, document.skills().size());
        assertEquals("Fundamentals", document.skills().get(0).name());
        assertEquals(1, document.profiles().size());
        ProfileEntry entry = document.profiles().get(0);
        assertEquals("DEVOPS_CLOUD", entry.code());
        assertEquals(List.of("Docker", "Kubernetes"), entry.categories());
        assertEquals(2, entry.positions().size());
        assertEquals(List.of("Docker", "Kubernetes"), entry.positions().get(1).categories());
        assertEquals(2, entry.allowedTypes().size());
        assertTrue(entry.announced());
    }

    @Test
    void dryRunPlansWithoutWritingAnything() {
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", "Conteneurs")),
                List.of(new SkillEntry("Fundamentals", null)),
                List.of(profileEntry("NEW", "Nouveau", "Description", 1, false, null,
                        Set.of(ChallengeType.SITUATIONAL_QCM),
                        List.of("Docker"),
                        List.of(positionEntry(DifficultyLevel.JUNIOR,
                                ChallengeType.SITUATIONAL_QCM, "Docker")))));
        stubEmptyDatabase();

        ConfigImportReport report = service().importConfig(document, true, false);

        assertTrue(report.dryRun());
        assertFalse(report.applied());
        assertTrue(report.errors().isEmpty());
        assertTrue(report.toCreate().stream().anyMatch(item -> item.type().equals("CATEGORY")));
        assertTrue(report.toCreate().stream().anyMatch(item -> item.type().equals("SKILL")));
        assertTrue(report.toCreate().stream().anyMatch(item -> item.type().equals("PROFILE")));
        verify(profileRepository, never()).save(any());
        verify(categoryRepository, never()).saveAll(any());
        verify(skillRepository, never()).saveAll(any());
        verify(placementPositionRepository, never()).saveAll(any());
    }

    @Test
    void importCreatesAnInactiveProfileWithLinksAndPositions() {
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", "Conteneurs")),
                List.of(new SkillEntry("Fundamentals", null)),
                List.of(profileEntry("NEW", "Nouveau", "Description", 1, false, null,
                        Set.of(ChallengeType.SITUATIONAL_QCM),
                        List.of("Docker"),
                        List.of(positionEntry(DifficultyLevel.JUNIOR,
                                ChallengeType.SITUATIONAL_QCM, "Docker")))));
        stubEmptyDatabase();
        List<Category> storedCategories = new ArrayList<>();
        when(categoryRepository.findAll()).thenAnswer(invocation -> List.copyOf(storedCategories));
        doAnswer(invocation -> {
            List<Category> saved = invocation.getArgument(0);
            storedCategories.addAll(saved);
            return null;
        }).when(categoryRepository).saveAll(any());
        when(profileRepository.save(any(Profile.class))).thenAnswer(invocation -> {
            Profile saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.applied());
        assertTrue(report.errors().isEmpty());
        ArgumentCaptor<Profile> profileCaptor = ArgumentCaptor.forClass(Profile.class);
        verify(profileRepository).save(profileCaptor.capture());
        Profile saved = profileCaptor.getValue();
        assertEquals("NEW", saved.getCode());
        assertFalse(saved.isActive());
        assertEquals(1, saved.getCategories().size());
        ArgumentCaptor<List<ProfilePlacementPosition>> positionsCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(placementPositionRepository).saveAll(positionsCaptor.capture());
        assertEquals(1, positionsCaptor.getValue().size());
        assertEquals("Docker", positionsCaptor.getValue().get(0).getCategories());
        assertEquals(1, positionsCaptor.getValue().get(0).getId().getDisplayOrder());
        verify(placementPositionRepository).deleteByIdProfileId(42L);
        verify(categoryRepository).saveAll(any());
        verify(skillRepository).saveAll(any());
    }

    @Test
    void importAddsMissingProfileCategoriesWithoutRemovingExistingLinks() {
        Profile existing = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", true, Set.of("Docker"));
        stubExisting(existing, List.of(category(1L, "Docker"), category(2L, "Kubernetes")));
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null), new CategoryEntry("Kubernetes", null)),
                List.of(),
                List.of(profileEntry("DEVOPS_CLOUD", "DevOps & Cloud", null, 1, false, null,
                        Set.of(), List.of("Docker", "Kubernetes"), null)));

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.applied());
        assertEquals(Set.of("Docker", "Kubernetes"),
                existing.getCategories().stream().map(Category::getName)
                        .collect(java.util.stream.Collectors.toSet()));
        assertTrue(report.toCreate().stream()
                .anyMatch(item -> item.type().equals("PROFILE_CATEGORY")
                        && item.key().equals("DEVOPS_CLOUD:Kubernetes")));
        verify(placementPositionRepository, never()).deleteByIdProfileId(any());
    }

    @Test
    void importDoesNotModifyExistingFieldsWithoutOverwrite() {
        Profile existing = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", true, Set.of("Docker"));
        stubExisting(existing, List.of(category(1L, "Docker")));
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null)),
                List.of(),
                List.of(profileEntry("DEVOPS_CLOUD", "Nom modifié", "Nouvelle description",
                        4, true, "Consignes", Set.of(ChallengeType.CODE_REVIEW),
                        List.of("Docker"), null)));

        ConfigImportReport report = service().importConfig(document, false, false);

        assertEquals("DevOps & Cloud", existing.getName());
        assertTrue(existing.isActive());
        assertTrue(report.warnings().stream().anyMatch(warning -> warning.contains("overwrite=false")));
        verify(placementPositionRepository, never()).deleteByIdProfileId(any());
    }

    @Test
    void importWithOverwriteUpdatesFieldsAndReplacesPositions() {
        Profile existing = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", true, Set.of("Docker"));
        stubExisting(existing, List.of(category(1L, "Docker")));
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null)),
                List.of(),
                List.of(profileEntry("DEVOPS_CLOUD", "DevOps renommé", "Description", 3, true,
                        "Nouvelles consignes", Set.of(ChallengeType.CODE_REVIEW),
                        List.of("Docker"),
                        List.of(
                                positionEntry(DifficultyLevel.JUNIOR,
                                        ChallengeType.CODE_REVIEW, "Docker"),
                                positionEntry(DifficultyLevel.ADVANCED,
                                        ChallengeType.CODE_REVIEW, "Docker")))));

        ConfigImportReport report = service().importConfig(document, false, true);

        assertEquals("DevOps renommé", existing.getName());
        assertEquals(3, existing.getDisplayOrder());
        assertTrue(existing.isAnnounced());
        assertEquals(Set.of(ChallengeType.CODE_REVIEW), existing.getAllowedTypes());
        assertTrue(existing.isActive());
        ArgumentCaptor<List<ProfilePlacementPosition>> positionsCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(placementPositionRepository).saveAll(positionsCaptor.capture());
        assertEquals(2, positionsCaptor.getValue().size());
        assertEquals(2, positionsCaptor.getValue().get(1).getId().getDisplayOrder());
        assertTrue(report.applied());
    }

    @Test
    void importKeepsExistingPositionsWithoutOverwrite() {
        Profile existing = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", true, Set.of("Docker"));
        stubExisting(existing, List.of(category(1L, "Docker")));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(10L))
                .thenReturn(List.of(position(10L, 1, DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Docker")));
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null)),
                List.of(),
                List.of(profileEntry("DEVOPS_CLOUD", "DevOps & Cloud", null, 1, false, null,
                        Set.of(), List.of("Docker"),
                        List.of(positionEntry(DifficultyLevel.ADVANCED,
                                ChallengeType.CODE_REVIEW, "Docker")))));

        ConfigImportReport report = service().importConfig(document, false, false);

        verify(placementPositionRepository, never()).deleteByIdProfileId(any());
        verify(placementPositionRepository, never()).saveAll(any());
        assertTrue(report.existing().stream()
                .anyMatch(item -> item.type().equals("POSITION")));
    }

    @Test
    void importIgnoresTheDeveloperProfileEntirely() {
        Profile developer = profile(1L, "DEVELOPER", "Développeur", true, Set.of("Java"));
        when(profileRepository.findAll()).thenReturn(List.of(developer));
        ConfigDocument document = document(
                List.of(),
                List.of(),
                List.of(profileEntry("DEVELOPER", "Nom modifié", "Description", 9, true, null,
                        Set.of(ChallengeType.CODE_REVIEW), List.of("Java"),
                        List.of(positionEntry(DifficultyLevel.ADVANCED,
                                ChallengeType.CODE_REVIEW, "Java")))));

        ConfigImportReport report = service().importConfig(document, false, true);

        assertEquals(1, report.ignored().size());
        assertEquals("DEVELOPER", report.ignored().get(0).key());
        assertEquals("Développeur", developer.getName());
        assertTrue(developer.getAllowedTypes().isEmpty());
        verify(profileRepository, never()).save(any());
        verify(placementPositionRepository, never()).deleteByIdProfileId(any());
    }

    @Test
    void importRejectsAnUnsupportedVersion() {
        ConfigDocument document = new ConfigDocument(2, List.of(), List.of(), List.of());

        ConfigImportReport report = service().importConfig(document, true, false);

        assertFalse(report.errors().isEmpty());
        assertEquals("version", report.errors().get(0).path());
    }

    @Test
    void importRejectsAnInvalidCategoryName() {
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker,Cloud", null)),
                List.of(), List.of());

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.errors().stream().anyMatch(issue -> issue.path().startsWith("categories[0]")));
        verify(categoryRepository, never()).saveAll(any());
    }

    @Test
    void importRejectsMoreThanTenPositions() {
        List<PositionEntry> positions = new ArrayList<>();
        for (int index = 0; index < 11; index++) {
            positions.add(positionEntry(DifficultyLevel.JUNIOR,
                    ChallengeType.SITUATIONAL_QCM, "Docker"));
        }
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null)),
                List.of(),
                List.of(profileEntry("NEW", "Nouveau", null, 0, false, null,
                        Set.of(), List.of("Docker"), positions)));
        stubEmptyDatabase();

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.errors().stream()
                .anyMatch(issue -> issue.path().equals("profiles[0].positions")));
        verify(profileRepository, never()).save(any());
    }

    @Test
    void importRejectsAPositionCategoryThatIsNotAttachedToTheProfile() {
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null), new CategoryEntry("Cloud", null)),
                List.of(),
                List.of(profileEntry("NEW", "Nouveau", null, 0, false, null,
                        Set.of(), List.of("Docker"),
                        List.of(positionEntry(DifficultyLevel.JUNIOR,
                                ChallengeType.SITUATIONAL_QCM, "Cloud")))));
        stubEmptyDatabase();

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.errors().stream()
                .anyMatch(issue -> issue.message().contains("Cloud")));
        verify(profileRepository, never()).save(any());
    }

    @Test
    void importRejectsGuidelinesLongerThanTwoThousandCharacters() {
        ConfigDocument document = document(
                List.of(),
                List.of(),
                List.of(profileEntry("NEW", "Nouveau", null, 0, false, "A".repeat(2001),
                        Set.of(), List.of(), null)));
        stubEmptyDatabase();

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.errors().stream()
                .anyMatch(issue -> issue.path().endsWith("generationGuidelines")));
    }

    @Test
    void secondIdenticalImportHasNothingToCreate() {
        Profile existing = profile(10L, "DEVOPS_CLOUD", "DevOps & Cloud", false, Set.of("Docker"));
        existing.setDescription("Description");
        existing.setDisplayOrder(1);
        existing.setAnnounced(false);
        existing.setGenerationGuidelines(null);
        existing.setAllowedTypes(Set.of(ChallengeType.SITUATIONAL_QCM));
        stubExisting(existing, List.of(category(1L, "Docker")));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(10L))
                .thenReturn(List.of(position(10L, 1, DifficultyLevel.JUNIOR,
                        ChallengeType.SITUATIONAL_QCM, "Docker")));
        ConfigDocument document = document(
                List.of(new CategoryEntry("Docker", null)),
                List.of(),
                List.of(profileEntry("DEVOPS_CLOUD", "DevOps & Cloud", "Description", 1, false,
                        null, Set.of(ChallengeType.SITUATIONAL_QCM), List.of("Docker"),
                        List.of(positionEntry(DifficultyLevel.JUNIOR,
                                ChallengeType.SITUATIONAL_QCM, "Docker")))));

        ConfigImportReport report = service().importConfig(document, false, false);

        assertTrue(report.toCreate().isEmpty());
        assertTrue(report.errors().isEmpty());
        assertFalse(report.existing().isEmpty());
    }

    private AdminConfigService service() {
        return new AdminConfigService(profileRepository, categoryRepository, skillRepository,
                placementPositionRepository, transactionTemplate);
    }

    private void stubEmptyDatabase() {
        lenient().when(categoryRepository.findAll()).thenReturn(List.of());
        lenient().when(skillRepository.findAll()).thenReturn(List.of());
        lenient().when(profileRepository.findAll()).thenReturn(List.of());
        lenient().when(profileRepository.findByCode(any())).thenReturn(Optional.empty());
    }

    private void stubExisting(Profile profile, List<Category> categories) {
        lenient().when(categoryRepository.findAll()).thenReturn(categories);
        lenient().when(skillRepository.findAll()).thenReturn(List.of());
        lenient().when(profileRepository.findAll()).thenReturn(List.of(profile));
        lenient().when(profileRepository.findByCode(profile.getCode())).thenReturn(Optional.of(profile));
    }

    private ConfigDocument document(
            List<CategoryEntry> categories,
            List<SkillEntry> skills,
            List<ProfileEntry> profiles) {
        return new ConfigDocument(1, categories, skills, profiles);
    }

    private ProfileEntry profileEntry(
            String code,
            String name,
            String description,
            Integer displayOrder,
            boolean announced,
            String guidelines,
            Set<ChallengeType> allowedTypes,
            List<String> categories,
            List<PositionEntry> positions) {
        return new ProfileEntry(code, name, description, displayOrder, announced, guidelines,
                allowedTypes, categories, positions);
    }

    private PositionEntry positionEntry(
            DifficultyLevel difficulty, ChallengeType type, String... categories) {
        return new PositionEntry(null, difficulty, type, List.of(categories));
    }

    private Profile profile(
            Long id, String code, String name, boolean active, Set<String> categoryNames) {
        Profile profile = new Profile(code, name, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setActive(active);
        Set<Category> categories = new HashSet<>();
        long categoryId = 1;
        for (String categoryName : categoryNames) {
            categories.add(category(categoryId++, categoryName));
        }
        profile.setCategories(categories);
        return profile;
    }

    private Category category(Long id, String name) {
        Category category = new Category(name, null);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    private Skill skill(Long id, String name) {
        Skill skill = new Skill(name, null);
        ReflectionTestUtils.setField(skill, "id", id);
        return skill;
    }

    private ProfilePlacementPosition position(
            Long profileId, int order, DifficultyLevel difficulty,
            ChallengeType type, String categories) {
        return new ProfilePlacementPosition(
                new ProfilePlacementPositionId(profileId, order), difficulty, type, categories);
    }
}
