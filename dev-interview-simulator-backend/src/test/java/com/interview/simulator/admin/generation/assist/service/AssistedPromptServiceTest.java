package com.interview.simulator.admin.generation.assist.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.admin.challenge.validation.ArchitectureValidator;
import com.interview.simulator.admin.challenge.validation.ChallengeTypeValidatorRegistry;
import com.interview.simulator.admin.challenge.validation.CodeLanguages;
import com.interview.simulator.admin.challenge.validation.CodeReviewValidator;
import com.interview.simulator.admin.challenge.validation.ProblemSolvingValidator;
import com.interview.simulator.admin.challenge.validation.SequentialReasoningValidator;
import com.interview.simulator.admin.challenge.validation.SituationalQcmValidator;
import com.interview.simulator.admin.generation.assist.dto.AssistedPromptRequest;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import com.interview.simulator.skill.repository.SkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssistedPromptServiceTest {

    private static final String EXAMPLE_MARKER = "Exemple de JSON complet et valide pour ce type";

    private final CategoryRepository categoryRepository = mock(CategoryRepository.class);
    private final SkillRepository skillRepository = mock(SkillRepository.class);
    private final ProfileRepository profileRepository = mock(ProfileRepository.class);
    private final AssistedPromptService service =
            new AssistedPromptService(categoryRepository, skillRepository, profileRepository);
    private final ChallengeTypeValidatorRegistry registry = new ChallengeTypeValidatorRegistry(
            new SituationalQcmValidator(),
            new ProblemSolvingValidator(),
            new CodeReviewValidator(),
            new ArchitectureValidator(),
            new SequentialReasoningValidator());

    @BeforeEach
    void stubsCatalogue() {
        Category java = category(1L, "Java");
        Category react = category(2L, "React");
        Skill tests = skill(3L, "Tests unitaires", "Conception de tests : stratégie, cas limites, mocking, TDD");
        Profile dev = profile(4L, "DEVELOPER", "Développeur",
                "Conception et développement d'applications logicielles.");
        when(categoryRepository.findAllById(any())).thenReturn(List.of(java, react));
        when(skillRepository.findAllById(any())).thenReturn(List.of(tests));
        when(profileRepository.findAllById(any())).thenReturn(List.of(dev));
    }

    @Test
    void prompt_PlaceLesReglesScenarioStepOrderParType() {
        List<ChallengeType> typesSansScenario = List.of(
                ChallengeType.SITUATIONAL_QCM,
                ChallengeType.PROBLEM_SOLVING,
                ChallengeType.CODE_REVIEW,
                ChallengeType.SEQUENTIAL_REASONING);
        for (ChallengeType type : typesSansScenario) {
            String prompt = service.buildPrompt(request(type));
            assertTrue(prompt.contains("scenario=null et stepOrder=null"),
                    "règle null absente pour " + type);
            assertFalse(prompt.contains("scenario et stepOrder sont obligatoires"),
                    "règle obligatoire inattendue pour " + type);
        }
        String architecture = service.buildPrompt(request(ChallengeType.ARCHITECTURE));
        assertTrue(architecture.contains("scenario et stepOrder sont obligatoires"));
        assertFalse(architecture.contains("scenario=null et stepOrder=null"));
    }

    @Test
    void prompt_ContientLesListesEtLesDefinitionsDeTaxonomie() {
        String prompt = service.buildPrompt(request(ChallengeType.SITUATIONAL_QCM));

        assertTrue(prompt.contains("Catégories techniques autorisées (noms exacts) : Java, React."));
        assertTrue(prompt.contains("Compétences autorisées (nom exact — description)"));
        assertTrue(prompt.contains("- Tests unitaires — Conception de tests : stratégie, cas limites, mocking, TDD"));
        assertTrue(prompt.contains("Profils destinataires (codes exacts) : DEVELOPER."));
        assertTrue(prompt.contains("Une catégorie = le sujet technique de la question"));
        assertTrue(prompt.contains("une compétence = la capacité que la question évalue"));
        assertTrue(prompt.contains("au moins une catégorie et au moins une compétence"));
        assertTrue(prompt.contains("choisies UNIQUEMENT parmi les listes autorisées"));
    }

    @Test
    void prompt_DemandeUniquementDuJsonSansMarkdown() {
        String prompt = service.buildPrompt(request(ChallengeType.CODE_REVIEW));

        assertTrue(prompt.contains("Réponds UNIQUEMENT avec un objet JSON"));
        assertTrue(prompt.contains("Envoie uniquement le JSON final, sans Markdown ni texte d'introduction"));
        assertFalse(prompt.contains("```"));
    }

    @Test
    void prompt_ExempleCompletParseEtValide_PourChaqueType() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (ChallengeType type : ChallengeType.values()) {
            String prompt = service.buildPrompt(request(type));
            String example = extractExample(prompt);
            ChallengeImportRequest parsed = mapper.readValue(example, ChallengeImportRequest.class);

            assertEquals(1, parsed.questions().size(), "exemple incomplet pour " + type);
            ImportedQuestion question = parsed.questions().get(0);
            assertEquals(type, question.type());
            assertEquals(DifficultyLevel.INTERMEDIATE, question.difficulty());
            assertEquals(type == ChallengeType.SITUATIONAL_QCM ? 70 : 90, question.estimatedTimeSeconds());
            assertNull(question.externalId());
            assertTrue(question.categories().containsAll(List.of("Java", "React")));
            assertTrue(question.skills().contains("Tests unitaires"));
            assertTrue(question.profiles().contains("DEVELOPER"));
            assertTrue(registry.get(type).validate(question).isEmpty(),
                    "exemple invalide pour " + type + " : " + registry.get(type).validate(question));

            if (type == ChallengeType.ARCHITECTURE) {
                assertEquals(4, question.options().size());
                assertNotNull(question.scenario());
                assertEquals(1, question.stepOrder());
                assertNotNull(question.revealedInformation());
                assertNotNull(question.tradeoff());
            } else {
                assertNull(question.scenario());
                assertNull(question.stepOrder());
            }
            if (type == ChallengeType.CODE_REVIEW) {
                assertNotNull(question.codeSnippet());
                assertTrue(CodeLanguages.isAllowed(question.codeLanguage()));
            } else {
                assertNull(question.codeSnippet());
            }
        }
    }

    @Test
    void prompt_DecritChaqueCompetanceEtMetLaRegleFundamentals_QuandSelectionne() {
        Skill tests = skill(3L, "Tests unitaires", "Conception de tests : stratégie, cas limites, mocking, TDD");
        Skill fundamentals = skill(6L, "Fundamentals", "Maîtrise des concepts de base et de la théorie");
        when(skillRepository.findAllById(any())).thenReturn(List.of(tests, fundamentals));
        AssistedPromptRequest request = new AssistedPromptRequest(
                Set.of(4L), Set.of(1L, 2L), Set.of(3L, 6L),
                DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, 5, null);

        String prompt = service.buildPrompt(request);

        assertTrue(prompt.contains("Compétences autorisées (nom exact — description)"));
        assertTrue(prompt.contains("- Fundamentals — Maîtrise des concepts de base et de la théorie"));
        assertTrue(prompt.contains("- Tests unitaires — Conception de tests : stratégie, cas limites, mocking, TDD"));
        assertTrue(prompt.contains(
                "Règle Fundamentals : question de connaissance ou de théorie sans scénario à diagnostiquer"));
        assertTrue(prompt.contains(
                "dès qu'une situation est à résoudre, choisir une autre compétence."));
    }

    @Test
    void prompt_RegleFundamentalsAbsente_SansLeSkillFundamentals() {
        String prompt = service.buildPrompt(request(ChallengeType.SITUATIONAL_QCM));

        assertFalse(prompt.contains("Règle Fundamentals"));
    }

    @Test
    void prompt_SansDescription_DecrireUniquementLeNom() {
        Skill fundamentals = skill(3L, "Fundamentals", null);
        when(skillRepository.findAllById(any())).thenReturn(List.of(fundamentals));

        String prompt = service.buildPrompt(request(ChallengeType.SITUATIONAL_QCM));

        assertTrue(prompt.contains("- Fundamentals\n"));
        assertFalse(prompt.contains("Fundamentals —"));
    }

    @Test
    void prompt_Developer_ConserveLesFormulationsActuellesEtAucunDomaine() {
        String problemSolving = service.buildPrompt(request(ChallengeType.PROBLEM_SOLVING));
        assertTrue(problemSolving.contains(
                "Un problème concret rencontré par une équipe de développement."));
        assertFalse(problemSolving.contains("Domaine professionnel du lot"));

        String architecture = service.buildPrompt(request(ChallengeType.ARCHITECTURE));
        assertTrue(architecture.contains("Refonte de l'API de facturation"));
        assertTrue(architecture.contains("Découper le service en modules par domaine."));
        assertTrue(architecture.contains("l'existant traite déjà 1 200 commandes par nuit"));

        String codeReview = service.buildPrompt(request(ChallengeType.CODE_REVIEW));
        assertTrue(codeReview.contains("extrait de code de 5 à 20 lignes"));
        assertTrue(codeReview.contains(CodeLanguages.promptList()));
    }

    @Test
    void prompt_ProfilNonDeveloper_DecritLeDomaineDuProfil() {
        Profile devops = devopsProfile();
        when(profileRepository.findAllById(any())).thenReturn(List.of(devops));

        String prompt = service.buildPrompt(new AssistedPromptRequest(
                Set.of(5L), Set.of(1L, 2L), Set.of(3L),
                DifficultyLevel.INTERMEDIATE, ChallengeType.PROBLEM_SOLVING, 5, null));

        assertTrue(prompt.contains("Domaine professionnel du lot (nom — description) :"));
        assertTrue(prompt.contains(
                "DevOps & Cloud — Industrialisation, déploiement et exploitation des applications."));
        assertFalse(prompt.contains("équipe de développement"));
        assertTrue(prompt.contains("Un problème concret rencontré dans un contexte professionnel réaliste."));
        assertTrue(prompt.contains("Profils destinataires (codes exacts) : DEVOPS_CLOUD."));
    }

    @Test
    void prompt_TypeNonAutoriseParLeProfil_EstRefuse() {
        Profile restrictive = profile(4L, "TEST", "Test", "Profil de test.");
        when(restrictive.getAllowedTypes()).thenReturn(Set.of(ChallengeType.CODE_REVIEW));
        when(profileRepository.findAllById(any())).thenReturn(List.of(restrictive));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.buildPrompt(request(ChallengeType.SITUATIONAL_QCM)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("TEST"));
    }

    @Test
    void prompt_ProfilNonDeveloper_NeutraliseLesExemplesArchitecture() {
        Profile devops = devopsProfile();
        when(profileRepository.findAllById(any())).thenReturn(List.of(devops));

        String prompt = service.buildPrompt(new AssistedPromptRequest(
                Set.of(5L), Set.of(1L, 2L), Set.of(3L),
                DifficultyLevel.INTERMEDIATE, ChallengeType.ARCHITECTURE, 5, null));

        assertTrue(prompt.contains("Refonte du processus de facturation"));
        assertTrue(prompt.contains("l'existant traite déjà 1 200 demandes par nuit"));
        assertTrue(prompt.contains("Découper le processus en étapes par domaine."));
        assertFalse(prompt.contains("API de facturation"));
        assertFalse(prompt.contains("microservice"));
    }

    @Test
    void prompt_ConsignesDuProfil_AjouteesQuandNonVides() {
        Profile devops = devopsProfile();
        when(devops.getGenerationGuidelines()).thenReturn("Commande de base au niveau Junior.");
        when(profileRepository.findAllById(any())).thenReturn(List.of(devops));

        String prompt = service.buildPrompt(new AssistedPromptRequest(
                Set.of(5L), Set.of(1L, 2L), Set.of(3L),
                DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, 5, null));

        assertTrue(prompt.contains("Consignes spécifiques au profil :\nCommande de base au niveau Junior."));
    }

    @Test
    void prompt_Developer_SansBlocDeConsignes() {
        String prompt = service.buildPrompt(request(ChallengeType.SITUATIONAL_QCM));

        assertFalse(prompt.contains("Consignes spécifiques au profil"));
    }

    @Test
    void prompt_SelectionMixte_ReunitLesNomsEtDescriptions() {
        Profile dev = profile(4L, "DEVELOPER", "Développeur",
                "Conception et développement d'applications logicielles.");
        Profile devops = devopsProfile();
        when(profileRepository.findAllById(any())).thenReturn(List.of(devops, dev));

        String prompt = service.buildPrompt(new AssistedPromptRequest(
                Set.of(4L, 5L), Set.of(1L, 2L), Set.of(3L),
                DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, 5, null));

        assertTrue(prompt.contains(
                "DevOps & Cloud — Industrialisation, déploiement et exploitation des applications."));
        assertTrue(prompt.contains(
                "Développeur — Conception et développement d'applications logicielles."));
        assertTrue(prompt.contains("Profils destinataires (codes exacts) : DEVELOPER, DEVOPS_CLOUD."));
    }

    @Test
    void prompt_ProfilNonDeveloper_ExempleCompletParseEtValide_PourChaqueType() throws Exception {
        Profile devops = devopsProfile();
        when(profileRepository.findAllById(any())).thenReturn(List.of(devops));
        ObjectMapper mapper = new ObjectMapper();
        for (ChallengeType type : ChallengeType.values()) {
            String prompt = service.buildPrompt(new AssistedPromptRequest(
                    Set.of(5L), Set.of(1L, 2L), Set.of(3L),
                    DifficultyLevel.INTERMEDIATE, type, 5, null));
            ChallengeImportRequest parsed = mapper.readValue(extractExample(prompt), ChallengeImportRequest.class);
            ImportedQuestion question = parsed.questions().get(0);
            assertTrue(question.profiles().contains("DEVOPS_CLOUD"));
            assertTrue(registry.get(type).validate(question).isEmpty(),
                    "exemple invalide pour " + type + " : " + registry.get(type).validate(question));
        }
    }

    private Profile devopsProfile() {
        return profile(5L, "DEVOPS_CLOUD", "DevOps & Cloud",
                "Industrialisation, déploiement et exploitation des applications.");
    }

    private String extractExample(String prompt) {
        int marker = prompt.indexOf(EXAMPLE_MARKER);
        assertTrue(marker >= 0, "exemple absent du prompt");
        int start = prompt.indexOf('{', marker);
        int end = prompt.indexOf("Envoie uniquement le JSON final", start);
        assertTrue(start >= 0 && end > start, "extraction de l'exemple impossible");
        return prompt.substring(start, end).trim();
    }

    private AssistedPromptRequest request(ChallengeType type) {
        return new AssistedPromptRequest(
                Set.of(4L),
                Set.of(1L, 2L),
                Set.of(3L),
                DifficultyLevel.INTERMEDIATE,
                type,
                5,
                null);
    }

    private Category category(Long id, String name) {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(id);
        when(category.getName()).thenReturn(name);
        return category;
    }

    private Skill skill(Long id, String name, String description) {
        Skill skill = mock(Skill.class);
        when(skill.getId()).thenReturn(id);
        when(skill.getName()).thenReturn(name);
        when(skill.getDescription()).thenReturn(description);
        return skill;
    }

    private Profile profile(Long id, String code, String name, String description) {
        Profile profile = mock(Profile.class);
        when(profile.getId()).thenReturn(id);
        when(profile.getCode()).thenReturn(code);
        when(profile.getName()).thenReturn(name);
        when(profile.getDescription()).thenReturn(description);
        when(profile.isActive()).thenReturn(true);
        return profile;
    }
}
