package com.interview.simulator.admin.challenge.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.simulator.admin.challenge.dto.ChallengeExportManifest;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.admin.challenge.validation.ArchitectureValidator;
import com.interview.simulator.admin.challenge.validation.ChallengeTypeValidatorRegistry;
import com.interview.simulator.admin.challenge.validation.CodeReviewValidator;
import com.interview.simulator.admin.challenge.validation.ProblemSolvingValidator;
import com.interview.simulator.admin.challenge.validation.SequentialReasoningValidator;
import com.interview.simulator.admin.challenge.validation.SituationalQcmValidator;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.entity.InterviewScenario;
import com.interview.simulator.challenge.entity.SelectionType;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.service.ChallengeIdentityService;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChallengeExportServiceTest {

    @Mock private ChallengeRepository challengeRepository;
    @Mock private ProfileRepository profileRepository;

    @Test
    void exportRefusesMissingDeveloperAndUnknownCodes() {
        ApiException missing = assertThrows(ApiException.class,
                () -> service().export(null, ContentStatus.VALIDATED, 0, 100));
        ApiException developer = assertThrows(ApiException.class,
                () -> service().export("DEVELOPER", ContentStatus.VALIDATED, 0, 100));
        when(profileRepository.findByCodeIn(Set.of("INCONNU"))).thenReturn(Set.of());
        ApiException unknown = assertThrows(ApiException.class,
                () -> service().export("INCONNU", ContentStatus.VALIDATED, 0, 100));

        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, developer.getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, unknown.getStatus());
    }

    @Test
    void exportRefusesAnOversizedOrNegativePage() {
        stubProfiles("DEVOPS_CLOUD");
        ApiException tooBig = assertThrows(ApiException.class,
                () -> service().export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 101));
        ApiException negative = assertThrows(ApiException.class,
                () -> service().export("DEVOPS_CLOUD", ContentStatus.VALIDATED, -1, 100));

        assertEquals(HttpStatus.BAD_REQUEST, tooBig.getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, negative.getStatus());
    }

    @Test
    void exportMapsAQuestionToTheImportFormatAndFiltersProfiles() {
        Challenge challenge = question(7L, "legacy-7", "Question exportable");
        challenge.getProfiles().add(profile("DEVELOPER", 1L));
        stubProfiles("DEVOPS_CLOUD");
        stubExport(List.of(challenge));

        ChallengeExportService.ExportPage page = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100);

        assertEquals(1, page.total());
        assertEquals(1, page.questions().size());
        ImportedQuestion exported = page.questions().get(0);
        assertEquals("local-7", exported.externalId());
        assertEquals("Question exportable", exported.question());
        assertEquals(ChallengeType.SITUATIONAL_QCM, exported.type());
        assertEquals(Set.of("Java"), exported.categories());
        assertEquals(Set.of("Fundamentals"), exported.skills());
        assertEquals(Set.of("DEVOPS_CLOUD"), exported.profiles());
        assertEquals(4, exported.options().size());
    }

    @Test
    void exportKeepsAdminAndDemoExternalIdentifiers() {
        Challenge admin = question(8L, "admin-abc", "Question admin");
        Challenge demo = question(9L, "demo-3", "Question demo");
        stubProfiles("DEVOPS_CLOUD");
        stubExport(List.of(admin, demo));

        List<ImportedQuestion> questions = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100).questions();

        assertEquals("admin-abc", questions.get(0).externalId());
        assertEquals("demo-3", questions.get(1).externalId());
    }

    @Test
    void exportDoesNotExcludeATooLongQuestion() {
        Challenge challenge = question(21L, "legacy-21", "Question trop longue");
        challenge.setContext("Contexte ".repeat(60).trim());
        challenge.setExplanation("Explication ".repeat(80).trim());
        challenge.setContentHash(identityService().contentHash(challenge));
        stubProfiles("DEVOPS_CLOUD");
        when(challengeRepository.findForExport(Set.of("DEVOPS_CLOUD"), ContentStatus.VALIDATED))
                .thenReturn(List.of(challenge));
        stubExport(List.of(challenge));

        ChallengeExportManifest manifest = service().manifest("DEVOPS_CLOUD", ContentStatus.VALIDATED);

        assertTrue(manifest.excludedQuestions().isEmpty());
        assertEquals(1, service().export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100).total());
    }

    @Test
    void exportExcludesAQuestionWithoutARequestedProfile() {
        Challenge challenge = question(10L, "legacy-10", "Question QA");
        challenge.getProfiles().clear();
        challenge.getProfiles().add(profile("QA_ENGINEER", 8L));
        stubProfiles("DEVOPS_CLOUD");
        stubExport(List.of(challenge));

        ChallengeExportService.ExportPage page = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100);
        ChallengeExportManifest manifest = manifestWith(List.of(challenge));

        assertEquals(1, page.total());
        assertTrue(page.questions().isEmpty());
        assertEquals(1, manifest.excluded());
        assertTrue(manifest.excludedQuestions().get(0).problems().get(0)
                .contains("Aucun des profils demandés"));
    }

    @Test
    void exportExcludesAQuestionRejectedByTheImportValidators() {
        Challenge challenge = question(11L, "legacy-11", "Question invalide");
        challenge.setSelectionType(SelectionType.MULTIPLE_CHOICE);
        challenge.setContentHash(identityService().contentHash(challenge));
        stubProfiles("DEVOPS_CLOUD");
        stubExport(List.of(challenge));

        ChallengeExportService.ExportPage page = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100);
        ChallengeExportManifest manifest = manifestWith(List.of(challenge));

        assertEquals(1, page.total());
        assertEquals(1, manifest.excluded());
        assertTrue(manifest.excludedQuestions().get(0).problems().stream()
                .anyMatch(problem -> problem.contains("SINGLE_CHOICE")));
    }

    @Test
    void exportExcludesAValidatedQuestionWithoutTaxonomy() {
        Challenge challenge = question(12L, "legacy-12", "Question sans compétence");
        challenge.getSkills().clear();
        challenge.setContentHash(identityService().contentHash(challenge));
        stubProfiles("DEVOPS_CLOUD");
        when(challengeRepository.findForExport(Set.of("DEVOPS_CLOUD"), ContentStatus.VALIDATED))
                .thenReturn(List.of(challenge));

        ChallengeExportManifest manifest = manifestWith(List.of(challenge));

        assertEquals(1, manifest.excluded());
        assertTrue(manifest.excludedQuestions().get(0).problems().stream()
                .anyMatch(problem -> problem.contains("compétence")));
    }

    @Test
    void theExportPreservesTheContentHash() {
        Challenge challenge = architectureQuestion(13L, "legacy-13");
        String storedHash = challenge.getContentHash();
        stubProfiles("DEVOPS_CLOUD");
        stubExport(List.of(challenge));

        ImportedQuestion exported = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 100).questions().get(0);

        assertEquals(storedHash, importService().contentHashOf(exported));
        assertEquals("local-13", exported.externalId());
        assertEquals("Scalabilité", exported.scenario());
        assertEquals("Description du scénario.", exported.scenarioDescription());
        assertEquals(1, exported.stepOrder());
    }

    @Test
    void exportPaginatesAndReportsTheTotal() {
        List<Challenge> questions = List.of(
                question(1L, "legacy-1", "Un"),
                question(2L, "legacy-2", "Deux"),
                question(3L, "legacy-3", "Trois"));
        stubProfiles("DEVOPS_CLOUD");
        stubExport(questions);

        ChallengeExportService.ExportPage first = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 0, 2);
        ChallengeExportService.ExportPage second = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 1, 2);
        ChallengeExportService.ExportPage empty = service()
                .export("DEVOPS_CLOUD", ContentStatus.VALIDATED, 5, 2);

        assertEquals(3, first.total());
        assertEquals(2, first.questions().size());
        assertEquals(1, second.questions().size());
        assertTrue(empty.questions().isEmpty());
        assertEquals(3, empty.total());
    }

    @Test
    void manifestListsCountersDistinctNamesAndExclusions() {
        Challenge valid = question(14L, "legacy-14", "Valide");
        Challenge invalid = question(15L, "legacy-15", "Invalide");
        invalid.setQuestion("");
        invalid.setContentHash(identityService().contentHash(invalid));
        stubProfiles("DEVOPS_CLOUD");
        when(challengeRepository.findForExport(Set.of("DEVOPS_CLOUD"), ContentStatus.VALIDATED))
                .thenReturn(List.of(valid, invalid));

        ChallengeExportManifest manifest = service().manifest("DEVOPS_CLOUD", ContentStatus.VALIDATED);

        assertEquals("VALIDATED", manifest.status());
        assertEquals(List.of("DEVOPS_CLOUD"), manifest.profileCodes());
        assertEquals(2, manifest.total());
        assertEquals(1, manifest.exportable());
        assertEquals(1, manifest.excluded());
        assertEquals(List.of("Java"), manifest.categories());
        assertEquals(List.of("Fundamentals"), manifest.skills());
        assertFalse(manifest.profiles().isEmpty());
        assertEquals(15L, manifest.excludedQuestions().get(0).id());
    }

    private void stubExport(List<Challenge> challenges) {
        when(challengeRepository.findExportIds(eq(Set.of("DEVOPS_CLOUD")), eq(ContentStatus.VALIDATED), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(2);
                    List<Long> ids = challenges.stream().map(Challenge::getId).toList();
                    int from = (int) Math.min(pageable.getOffset(), ids.size());
                    int to = Math.min(from + pageable.getPageSize(), ids.size());
                    return new PageImpl<>(ids.subList(from, to), pageable, ids.size());
                });
        lenient().when(challengeRepository.findAllById(any())).thenAnswer(invocation -> {
            Set<Long> wanted = new java.util.HashSet<>();
            ((Iterable<Long>) invocation.getArgument(0)).forEach(wanted::add);
            return challenges.stream().filter(challenge -> wanted.contains(challenge.getId())).toList();
        });
    }

    private ChallengeExportManifest manifestWith(List<Challenge> challenges) {
        stubProfiles("DEVOPS_CLOUD");
        when(challengeRepository.findForExport(Set.of("DEVOPS_CLOUD"), ContentStatus.VALIDATED))
                .thenReturn(challenges);
        return service().manifest("DEVOPS_CLOUD", ContentStatus.VALIDATED);
    }

    private void stubProfiles(String... codes) {
        Set<Profile> profiles = java.util.Arrays.stream(codes)
                .map(code -> profile(code, (long) code.hashCode()))
                .collect(java.util.stream.Collectors.toSet());
        when(profileRepository.findByCodeIn(new java.util.HashSet<>(List.of(codes))))
                .thenReturn(profiles);
    }

    private ChallengeExportService service() {
        return new ChallengeExportService(challengeRepository, profileRepository, importService());
    }

    private ChallengeImportService importService() {
        ChallengeTypeValidatorRegistry registry = new ChallengeTypeValidatorRegistry(
                new SituationalQcmValidator(),
                new ProblemSolvingValidator(),
                new CodeReviewValidator(),
                new ArchitectureValidator(),
                new SequentialReasoningValidator());
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        return new ChallengeImportService(
                null, null, null, null, null, registry, identityService(), null,
                new ObjectMapper(), validator);
    }

    private ChallengeIdentityService identityService() {
        return new ChallengeIdentityService();
    }

    private Challenge question(long id, String externalId, String label) {
        Challenge challenge = new Challenge();
        ReflectionTestUtils.setField(challenge, "id", id);
        challenge.setExternalId(externalId);
        challenge.setTitle("Titre " + id);
        challenge.setType(ChallengeType.SITUATIONAL_QCM);
        challenge.setDifficulty(DifficultyLevel.JUNIOR);
        challenge.setSelectionType(SelectionType.SINGLE_CHOICE);
        challenge.setQuestion(label);
        challenge.setStatus(ContentStatus.VALIDATED);
        challenge.setPoints(10);
        addOption(challenge, "Bonne réponse", true, 0);
        addOption(challenge, "Mauvaise 1", false, 1);
        addOption(challenge, "Mauvaise 2", false, 2);
        addOption(challenge, "Mauvaise 3", false, 3);
        challenge.getCategories().add(new Category("Java", null));
        challenge.getSkills().add(new Skill("Fundamentals", null));
        challenge.getProfiles().add(profile("DEVOPS_CLOUD", 10L));
        challenge.setContentHash(identityService().contentHash(challenge));
        return challenge;
    }

    private Challenge architectureQuestion(long id, String externalId) {
        Challenge challenge = new Challenge();
        ReflectionTestUtils.setField(challenge, "id", id);
        challenge.setExternalId(externalId);
        challenge.setTitle("Architecture " + id);
        challenge.setType(ChallengeType.ARCHITECTURE);
        challenge.setDifficulty(DifficultyLevel.ADVANCED);
        challenge.setSelectionType(SelectionType.SINGLE_CHOICE);
        challenge.setQuestion("Quelle étape ?");
        challenge.setStatus(ContentStatus.VALIDATED);
        challenge.setRevealedInformation("Repère");
        challenge.setTradeoff("Compromis");
        InterviewScenario scenario = new InterviewScenario();
        scenario.setTitle("Scalabilité");
        scenario.setDescription("Description du scénario.");
        scenario.setMode(ChallengeType.ARCHITECTURE);
        challenge.setScenario(scenario);
        challenge.setStepOrder(1);
        addOption(challenge, "Étape correcte", true, 0);
        addOption(challenge, "Étape 2", false, 1);
        addOption(challenge, "Étape 3", false, 2);
        addOption(challenge, "Étape 4", false, 3);
        challenge.getCategories().add(new Category("Architecture", null));
        challenge.getSkills().add(new Skill("Architecture Reasoning", null));
        challenge.getProfiles().add(profile("DEVOPS_CLOUD", 10L));
        challenge.setContentHash(identityService().contentHash(challenge));
        return challenge;
    }

    private void addOption(Challenge challenge, String content, boolean correct, int order) {
        ChallengeOption option = new ChallengeOption();
        option.setChallenge(challenge);
        option.setContent(content);
        option.setCorrect(correct);
        option.setDisplayOrder(order);
        challenge.getOptions().add(option);
    }

    private Profile profile(String code, Long id) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setActive(false);
        return profile;
    }
}
