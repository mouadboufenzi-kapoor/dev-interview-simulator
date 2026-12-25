package com.interview.simulator.admin.challenge.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.simulator.admin.challenge.dto.ChallengeImportReport;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedOption;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.admin.challenge.validation.ArchitectureValidator;
import com.interview.simulator.admin.challenge.validation.ChallengeTypeValidatorRegistry;
import com.interview.simulator.admin.challenge.validation.CodeReviewValidator;
import com.interview.simulator.admin.challenge.validation.ProblemSolvingValidator;
import com.interview.simulator.admin.challenge.validation.SequentialReasoningValidator;
import com.interview.simulator.admin.challenge.validation.SituationalQcmValidator;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.entity.InterviewScenario;
import com.interview.simulator.challenge.entity.SelectionType;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.repository.InterviewScenarioRepository;
import com.interview.simulator.challenge.service.ChallengeIdentityService;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import com.interview.simulator.skill.repository.SkillRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChallengeImportServiceTest {

    private static final String EXTERNAL_ID = "p42-devops-cloud-intermediate-001";
    private static final String SCENARIO_TITLE = "DevOps & Cloud — Incident Kubernetes";
    private static final String SCENARIO_DESCRIPTION = "Un déploiement vient de casser la production. L'équipe doit qualifier l'incident avant de stabiliser le service.";
    private static final String CONTENT_HASH = "hash-scenario-pilote";

    @Mock private ChallengeRepository challengeRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private SkillRepository skillRepository;
    @Mock private ProfileRepository profileRepository;
    @Mock private InterviewScenarioRepository interviewScenarioRepository;
    @Mock private ChallengeIdentityService challengeIdentityService;
    @Mock private TransactionTemplate transactionTemplate;

    private ChallengeImportService importService;
    private Profile devops;

    @BeforeEach
    void setUp() {
        Validator beanValidator = Validation.buildDefaultValidatorFactory().getValidator();
        ChallengeTypeValidatorRegistry registry = new ChallengeTypeValidatorRegistry(
                new SituationalQcmValidator(),
                new ProblemSolvingValidator(),
                new CodeReviewValidator(),
                new ArchitectureValidator(),
                new SequentialReasoningValidator());
        importService = new ChallengeImportService(
                challengeRepository,
                categoryRepository,
                skillRepository,
                profileRepository,
                interviewScenarioRepository,
                registry,
                challengeIdentityService,
                transactionTemplate,
                new ObjectMapper(),
                beanValidator);
        devops = new Profile("DEVOPS_CLOUD", "DevOps & Cloud", null);
        ReflectionTestUtils.setField(devops, "id", 2L);
        devops.setActive(true);
    }

    @Test
    void architectureStepIsImportedForNonDeveloperProfileOnceTheTypeIsAllowed() {
        allowArchitecture(true);
        stubArchitectureImport();

        ChallengeImportReport report = importService.importQuestions(
                List.of(architectureStep()), ContentStatus.VALIDATED, false);

        assertEquals(0, report.errors().size());
        assertEquals(1, report.planned().created());
        ArgumentCaptorHolder captor = captureSavedChallenge();
        assertEquals(ChallengeType.ARCHITECTURE, captor.challenge.getType());
        assertNotNull(captor.challenge.getScenario());
        assertEquals(SCENARIO_TITLE, captor.challenge.getScenario().getTitle());
        assertEquals(SCENARIO_DESCRIPTION, captor.challenge.getScenario().getDescription());
        assertEquals(1, captor.challenge.getStepOrder());
        assertEquals(4, captor.challenge.getOptions().size());
        assertTrue(captor.challenge.getProfiles().contains(devops));
    }

    @Test
    void architectureStepIsRejectedForNonDeveloperProfileWhenTheTypeIsClosed() {
        allowArchitecture(false);
        when(challengeIdentityService.contentHash(any(Challenge.class))).thenReturn(CONTENT_HASH);
        when(challengeRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());
        when(challengeRepository.findByContentHash(CONTENT_HASH)).thenReturn(List.of());
        when(categoryRepository.findByNameIn(Set.of("Cloud")))
                .thenReturn(Set.of(new Category("Cloud", "Services cloud")));
        when(skillRepository.findByNameIn(Set.of("Problem Solving")))
                .thenReturn(Set.of(new Skill("Problem Solving", "Résolution")));
        when(profileRepository.findByCodeIn(Set.of("DEVOPS_CLOUD"))).thenReturn(Set.of(devops));
        stubTransaction();

        ChallengeImportReport report = importService.importQuestions(
                List.of(architectureStep()), ContentStatus.VALIDATED, false);

        assertEquals(1, report.errors().size());
        assertTrue(report.errors().get(0).reason().contains("n'est pas autorisé"));
        verify(challengeRepository, never()).save(any(Challenge.class));
    }

    @Test
    void tooLongQcmIsRejectedInDryRunAndRealImport() {
        ImportedQuestion tooLong = qcmQuestion("qcm-trop-long", words(46));

        ChallengeImportReport dryRun = importService.importQuestions(
                List.of(tooLong), ContentStatus.VALIDATED, true);
        ChallengeImportReport real = importService.importQuestions(
                List.of(tooLong), ContentStatus.VALIDATED, false);

        assertEquals(1, dryRun.errors().size());
        assertTrue(dryRun.errors().get(0).reason().contains("trop longue : explication 46/45 mots"));
        assertEquals(1, real.errors().size());
        assertTrue(real.errors().get(0).reason().contains("trop longue : explication 46/45 mots"));
        verify(challengeRepository, never()).save(any(Challenge.class));
    }

    @Test
    void importWithAllowLongQuestionsAcceptsATooLongQcm() {
        devops.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        when(challengeIdentityService.contentHash(any(Challenge.class))).thenReturn(CONTENT_HASH);
        when(challengeRepository.findByExternalId("qcm-trop-long")).thenReturn(Optional.empty());
        when(challengeRepository.findByContentHash(CONTENT_HASH)).thenReturn(List.of());
        when(categoryRepository.findByNameIn(Set.of("Cloud")))
                .thenReturn(Set.of(new Category("Cloud", "Services cloud")));
        when(skillRepository.findByNameIn(Set.of("Problem Solving")))
                .thenReturn(Set.of(new Skill("Problem Solving", "Résolution")));
        when(profileRepository.findByCodeIn(Set.of("DEVOPS_CLOUD"))).thenReturn(Set.of(devops));
        when(challengeRepository.save(any(Challenge.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        stubTransaction();

        ChallengeImportReport report = importService.importQuestions(
                List.of(qcmQuestion("qcm-trop-long", words(46))), ContentStatus.VALIDATED, false,
                Set.of(), false, true);

        assertEquals(0, report.errors().size());
        assertEquals(1, report.planned().created());
        verify(challengeRepository).save(any(Challenge.class));
    }

    private void allowArchitecture(boolean allowed) {
        devops.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        if (allowed) {
            devops.getAllowedTypes().add(ChallengeType.ARCHITECTURE);
        }
    }

    private void stubArchitectureImport() {
        when(challengeIdentityService.contentHash(any(Challenge.class))).thenReturn(CONTENT_HASH);
        when(challengeRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());
        when(challengeRepository.findByContentHash(CONTENT_HASH)).thenReturn(List.of());
        when(categoryRepository.findByNameIn(Set.of("Cloud")))
                .thenReturn(Set.of(new Category("Cloud", "Services cloud")));
        when(skillRepository.findByNameIn(Set.of("Problem Solving")))
                .thenReturn(Set.of(new Skill("Problem Solving", "Résolution")));
        when(profileRepository.findByCodeIn(Set.of("DEVOPS_CLOUD"))).thenReturn(Set.of(devops));
        when(interviewScenarioRepository.findByTitle(SCENARIO_TITLE)).thenReturn(Optional.empty());
        when(interviewScenarioRepository.save(any(InterviewScenario.class))).thenAnswer(invocation -> {
            InterviewScenario scenario = invocation.getArgument(0);
            ReflectionTestUtils.setField(scenario, "id", 88L);
            return scenario;
        });
        when(challengeRepository.existsByScenarioIdAndStepOrder(88L, 1)).thenReturn(false);
        when(challengeRepository.save(any(Challenge.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        stubTransaction();
    }

    private void stubTransaction() {
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    private ArgumentCaptorHolder captureSavedChallenge() {
        org.mockito.ArgumentCaptor<Challenge> captor =
                org.mockito.ArgumentCaptor.forClass(Challenge.class);
        verify(challengeRepository).save(captor.capture());
        return new ArgumentCaptorHolder(captor.getValue());
    }

    private ImportedQuestion architectureStep() {
        return new ImportedQuestion(
                EXTERNAL_ID,
                "Étape 1 — Qualifier l'incident",
                ChallengeType.ARCHITECTURE,
                DifficultyLevel.INTERMEDIATE,
                SelectionType.SINGLE_CHOICE,
                "Une alerte indique que les pods redémarrent en boucle après un déploiement.",
                "Quelle est la première action à mener ?",
                null,
                null,
                "Il faut d'abord qualifier l'incident et vérifier le déploiement en cours.",
                "Repère : le déploiement précédent n'a pas été annulé.",
                "Compromis : stabiliser plutôt que comprendre immédiatement la cause racine.",
                90,
                10,
                Set.of("Cloud"),
                Set.of("Problem Solving"),
                Set.of("DEVOPS_CLOUD"),
                SCENARIO_TITLE,
                SCENARIO_DESCRIPTION,
                1,
                List.of(
                        new ImportedOption("Annuler le déploiement en cours", true, null, null, 1),
                        new ImportedOption("Supprimer le namespace", false, null, null, 2),
                        new ImportedOption("Redémarrer tous les nœuds", false, null, null, 3),
                        new ImportedOption("Ignorer l'alerte jusqu'au lendemain", false, null, null, 4)));
    }

    private ImportedQuestion qcmQuestion(String externalId, String explanation) {
        return new ImportedQuestion(
                externalId,
                "Question QCM",
                ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR,
                SelectionType.SINGLE_CHOICE,
                "Un service répond lentement.",
                "Que faire d'abord ?",
                null,
                null,
                explanation,
                null,
                null,
                90,
                10,
                Set.of("Cloud"),
                Set.of("Problem Solving"),
                Set.of("DEVOPS_CLOUD"),
                null,
                null,
                null,
                List.of(
                        new ImportedOption("Lire les métriques", true, null, null, 0),
                        new ImportedOption("Redémarrer le service", false, null, null, 1),
                        new ImportedOption("Changer de version", false, null, null, 2),
                        new ImportedOption("Ajouter des connexions", false, null, null, 3)));
    }

    private String words(int count) {
        return String.join(" ", java.util.Collections.nCopies(count, "mot"));
    }

    private record ArgumentCaptorHolder(Challenge challenge) {
    }
}
