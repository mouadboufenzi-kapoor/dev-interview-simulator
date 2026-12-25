package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.service.DebriefSignals.Observation;
import com.interview.simulator.assistant.service.DebriefSignals.SignalType;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.simulation.dto.SimulationResultDTO.CompetencyResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebriefFallbackWriterTest {

    private static final Long SIMULATION_ID = 42L;
    private static final String NO_HIRE_OPENING =
            "Si tu étais en face de moi demain, je te dirais que tu n'es pas prêt pour ce poste.";
    private static final String NOT_YET_OPENING =
            "Si tu étais en face de moi demain, je te dirais qu'il te manque encore pas mal de choses "
                    + "avant de passer des entretiens.";
    private static final String HIRE_WITH_RESERVE_OPENING =
            "Si tu étais en face de moi demain, je te prendrais, mais je ne te lâcherais pas sur ce point.";
    private static final String HIRE_OPENING =
            "Si tu étais en face de moi demain, je te prendrais. Mais il faudrait me prouver que c'était bien toi.";
    private static final String EXPECTED_DEBRIEF =
            NOT_YET_OPENING + " "
                    + "58 % en Développeur Junior (7/12). "
                    + "Ton point faible, c'est Docker (1/4) : un recruteur te ferait travailler ça. "
                    + "Travaille Docker avec une simulation ciblée.";

    private final DebriefFallbackWriter writer = new DebriefFallbackWriter(
            new DebriefVoiceSelector(), new DebriefOpenings());

    @Test
    void verdictChosenByScoreNamesWeakestAndAction() {
        List<CompetencyResult> categories = List.of(
                new CompetencyResult(2L, "SQL", 4, 4),
                new CompetencyResult(1L, "Docker", 1, 4));
        List<CompetencyResult> weak = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        String text = writer.write(facts(58, 7, 12, categories, weak));

        assertEquals(EXPECTED_DEBRIEF, text);
        assertFalse(text.contains("Tu passes de"));
    }

    @Test
    void lowScoreGivesNoHireVerdict() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        String text = writer.write(facts(25, 1, 4, categories, categories));

        assertTrue(text.startsWith(
                NO_HIRE_OPENING + " "
                        + "25 % en Développeur Junior (1/4)."));
        assertTrue(text.contains("Ton point faible, c'est Docker (1/4)"));
        assertTrue(text.endsWith("Travaille Docker avec une simulation ciblée."));
    }

    @Test
    void nextStepTargetsWeakestCompetencyBelowHireThreshold() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        DebriefNextStep step = writer.nextStep(facts(58, 7, 12, categories, categories));

        assertEquals(DebriefNextStep.KIND_TARGETED, step.kind());
        assertEquals("Travailler Docker", step.label());
        assertEquals(DifficultyLevel.JUNIOR, step.simulation().difficulty());
        assertEquals(ChallengeType.SITUATIONAL_QCM, step.simulation().mode());
        assertEquals(List.of(1L), step.simulation().categoryIds().stream().toList());
        assertTrue(step.simulation().skillIds().isEmpty());
    }

    @Test
    void nextStepRepeatsSimulationWithoutWeakPointBelowHireThreshold() {
        DebriefNextStep step = writer.nextStep(facts(58, 7, 12, List.of(), List.of()));

        assertEquals(DebriefNextStep.KIND_REPEAT, step.kind());
        assertEquals("Relancer une simulation", step.label());
        assertEquals(DifficultyLevel.JUNIOR, step.simulation().difficulty());
        assertEquals(ChallengeType.SITUATIONAL_QCM, step.simulation().mode());
    }

    @Test
    void nextStepContinuesPlacementWithNextLevel() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        DebriefNextStep step = writer.nextStep(
                placementFacts(58, 7, 12, categories, categories, "Intermédiaire"));

        assertEquals(DebriefNextStep.KIND_PLACEMENT_CONTINUE, step.kind());
        assertEquals("Continuer en niveau Intermédiaire", step.label());
        assertNull(step.simulation());
    }

    @Test
    void nextStepLevelsUpAfterHireThresholdAtJuniorAndIntermediate() {
        DebriefNextStep fromJunior = writer.nextStep(facts(80, 8, 10, List.of(), List.of()));
        DebriefNextStep fromIntermediate = writer.nextStep(
                withLevel(facts(80, 8, 10, List.of(), List.of()), "Junior", "Intermédiaire"));

        assertEquals(DebriefNextStep.KIND_LEVEL_UP, fromJunior.kind());
        assertEquals("Passer en Intermédiaire", fromJunior.label());
        assertEquals(DifficultyLevel.INTERMEDIATE, fromJunior.simulation().difficulty());
        assertEquals(DebriefNextStep.KIND_LEVEL_UP, fromIntermediate.kind());
        assertEquals("Passer en Avancé", fromIntermediate.label());
        assertEquals(DifficultyLevel.ADVANCED, fromIntermediate.simulation().difficulty());
    }

    @Test
    void nextStepConfirmsAdvancedAfterHireThreshold() {
        DebriefNextStep step = writer.nextStep(
                withLevel(facts(80, 8, 10, List.of(), List.of()), "Senior", "Avancé"));

        assertEquals(DebriefNextStep.KIND_CONFIRM, step.kind());
        assertEquals("Confirmer en Avancé", step.label());
        assertEquals(DifficultyLevel.ADVANCED, step.simulation().difficulty());
    }

    @Test
    void mediumScoreGivesHireWithReserveVerdict() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 3, 4));

        String text = writer.write(facts(70, 3, 4, categories, List.of()));

        assertTrue(text.startsWith(
                HIRE_WITH_RESERVE_OPENING + " "
                        + "70 % en Développeur Junior (3/4)."));
    }

    @Test
    void perfectScoreGivesHireVerdictAndConfirmationAction() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));

        String text = writer.write(facts(100, 4, 4, categories, List.of()));

        assertTrue(text.startsWith(
                HIRE_OPENING + " "
                        + "100 % en Développeur Junior (4/4)."));
        assertTrue(text.contains("Aucun point faible"));
        assertTrue(text.endsWith("Passe en Intermédiaire pour confirmer ta progression."));
    }

    @Test
    void fiftyPercentGivesNotYetVerdict() {
        CompetencyResult docker = new CompetencyResult(1L, "Docker", 1, 2);

        String text = writer.write(facts(50, 1, 2, List.of(docker), List.of(docker)));

        assertTrue(text.startsWith(NOT_YET_OPENING + " 50 % en Développeur Junior (1/2)."));
        assertTrue(text.contains("Ton point faible, c'est Docker (1/2)"));
        assertTrue(text.endsWith("Travaille Docker avec une simulation ciblée."));
    }

    @Test
    void hireVerdictRespectsEachScoreThreshold() {
        DebriefFallbackWriter.DebriefFacts base = facts(80, 8, 10, List.of(), List.of());

        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE, writer.hireVerdict(base));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE,
                writer.hireVerdict(facts(79, 79, 100, List.of(), List.of())));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE,
                writer.hireVerdict(facts(65, 65, 100, List.of(), List.of())));
        assertEquals(DebriefFallbackWriter.HireVerdict.NOT_YET,
                writer.hireVerdict(facts(64, 64, 100, List.of(), List.of())));
        assertEquals(DebriefFallbackWriter.HireVerdict.NOT_YET,
                writer.hireVerdict(facts(50, 50, 100, List.of(), List.of())));
        assertEquals(DebriefFallbackWriter.HireVerdict.NO_HIRE,
                writer.hireVerdict(facts(49, 49, 100, List.of(), List.of())));
    }

    @Test
    void highScoreWithTooLowEstimatedLevelGivesHireWithReserve() {
        DebriefFallbackWriter.DebriefFacts base = facts(80, 8, 10, List.of(), List.of());
        DebriefFallbackWriter.DebriefFacts beginner = withLevel(base, "Débutant", "Junior");

        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE, writer.hireVerdict(beginner));
        assertTrue(writer.write(beginner).startsWith(
                HIRE_WITH_RESERVE_OPENING + " 80 % en Développeur Junior (8/10)."));
    }

    @Test
    void classicSimulationWithoutEstimatedLevelUsesScoreOnly() {
        DebriefFallbackWriter.DebriefFacts base = facts(80, 8, 10, List.of(), List.of());
        DebriefFallbackWriter.DebriefFacts withoutLevel = withLevel(base, null, "Junior");

        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE, writer.hireVerdict(withoutLevel));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE,
                writer.hireVerdict(withLevel(facts(79, 79, 100, List.of(), List.of()), null, "Junior")));
    }

    @Test
    void placementTestNeedsJuniorIntermediateForHire() {
        DebriefFallbackWriter.DebriefFacts base = placementFacts(85, 8, 10, List.of(), List.of(), "Intermédiaire");
        DebriefFallbackWriter.DebriefFacts junior = withLevel(base, "Junior", "Junior");
        DebriefFallbackWriter.DebriefFacts juniorIntermediate =
                withLevel(base, "Junior – Intermédiaire", "Junior");

        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE, writer.hireVerdict(junior));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE, writer.hireVerdict(juniorIntermediate));
    }

    @Test
    void advancedSimulationNeedsSeniorForHire() {
        DebriefFallbackWriter.DebriefFacts base = facts(85, 8, 10, List.of(), List.of());

        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE_WITH_RESERVE,
                writer.hireVerdict(withLevel(base, "Intermédiaire", "Avancé")));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE,
                writer.hireVerdict(withLevel(base, "Senior", "Avancé")));
        assertEquals(DebriefFallbackWriter.HireVerdict.HIRE,
                writer.hireVerdict(withLevel(base, "Avancé à confirmer", "Avancé")));
    }

    @Test
    void writeStartsWithOpeningThenKeepsComparisonObservationAndAction() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));
        DebriefFallbackWriter.DebriefFacts base = facts(58, 7, 12, categories, categories);
        String text = writer.write(withComparison(withObservations(base, List.of(
                new Observation(SignalType.CHRONO, "Chrono : 2 questions hors temps sur 12"))), 40));

        assertTrue(text.startsWith(
                NOT_YET_OPENING + " 58 % en Développeur Junior (7/12). "
                        + "Par rapport à ta simulation précédente, tu progresses : 40 % avant, 58 % maintenant."));
        assertEquals(5, text.split("\\. ").length + (text.endsWith(".") ? 0 : 1));
    }

    @Test
    void comparisonAddsProgressSentence() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));

        String text = writer.write(withComparison(facts(62, 8, 12, categories, List.of()), 45));

        assertTrue(text.contains(
                "Par rapport à ta simulation précédente, tu progresses : 45 % avant, 62 % maintenant."));
        assertFalse(text.contains("Ton point fort"));
    }

    @Test
    void comparisonNamesRegressionAndStagnation() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));

        String regression = writer.write(withComparison(facts(40, 2, 5, categories, List.of()), 62));
        String stagnation = writer.write(withComparison(facts(62, 8, 12, categories, List.of()), 62));

        assertTrue(regression.contains(
                "Par rapport à ta simulation précédente, tu recules : 62 % avant, 40 % maintenant."));
        assertTrue(stagnation.contains(
                "Par rapport à ta simulation précédente, tu stagnes : 62 % avant, 62 % maintenant."));
    }

    @Test
    void profileHistoryCreatesLinkAcrossTypes() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));

        String text = writer.write(withHistory(
                facts(70, 3, 4, categories, List.of()),
                new DebriefFallbackWriter.ProfileHistory(1, "test de niveau", "Junior", 67)));

        assertTrue(text.contains(
                "Par rapport à ta simulation précédente (test de niveau, Junior), tu progresses : 67 % avant, 70 % maintenant."));
    }

    @Test
    void placementWithNextLevelRecommendsContinuingAndWatchesWeakest() {
        List<CompetencyResult> categories = List.of(
                new CompetencyResult(2L, "SQL", 4, 4),
                new CompetencyResult(1L, "Docker", 1, 4));
        List<CompetencyResult> weak = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        String text = writer.write(placementFacts(58, 7, 12, categories, weak, "Intermédiaire"));

        assertTrue(text.contains("Continue en niveau Intermédiaire, en surveillant Docker."));
        assertFalse(text.contains("Lance une simulation ciblée"));
    }

    @Test
    void firstObservationReplacesWeakPointSentence() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));
        DebriefFallbackWriter.DebriefFacts base = facts(58, 7, 12, categories, categories);
        DebriefFallbackWriter.DebriefFacts withObservation = withObservations(base, List.of(
                new Observation(SignalType.CHRONO, "Chrono : 2 questions hors temps sur 12")));

        String text = writer.write(withObservation);

        assertTrue(text.startsWith(
                NOT_YET_OPENING + " "
                        + "58 % en Développeur Junior (7/12)."));
        assertTrue(text.contains("Tu laisses passer le chrono sur plusieurs questions : tranche plus vite quand tu hésites."));
        assertFalse(text.contains("Ton point faible"));
        assertTrue(text.endsWith("Travaille Docker avec une simulation ciblée."));
    }

    @Test
    void eachObservationTypeHasItsOwnFixedSentence() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));
        DebriefFallbackWriter.DebriefFacts base = facts(58, 7, 12, categories, categories);
        List<String> sentences = List.of(
                sentenceFor(base, SignalType.INATTENTION,
                        "Tes erreurs viennent surtout de questions plus faciles que celles que tu as réussies : relis chaque option avant de valider."),
                sentenceFor(base, SignalType.PRECIPITATION,
                        "Tu réponds trop vite sur les questions que tu rates : prends le temps de relire chaque option avant de valider."),
                sentenceFor(base, SignalType.CHRONO,
                        "Tu laisses passer le chrono sur plusieurs questions : tranche plus vite quand tu hésites."),
                sentenceFor(base, SignalType.REGULARITY_DROP,
                        "Tu perds en précision sur la fin du test : garde ton rythme jusqu'à la dernière question."),
                sentenceFor(base, SignalType.REGULARITY_RISE,
                        "Tu montes en puissance au fil du test : garde cette concentration dès le début."),
                sentenceFor(base, SignalType.HARD_EASE,
                        "Tu réussis les questions les plus difficiles avec aisance : c'est un vrai point fort."),
                sentenceFor(base, SignalType.RELIABILITY,
                        "Tu ne fais aucune erreur sur les questions Junior : tes bases sont solides."),
                sentenceFor(base, SignalType.PACE_FAST,
                        "Tu réponds très vite : vérifie que tu ne bâcles pas."),
                sentenceFor(base, SignalType.PACE_SLOW,
                        "Tu prends beaucoup de temps par question : en entretien réel, il faudra trancher plus vite."));

        assertEquals(9, sentences.stream().distinct().count());
        sentences.forEach(sentence -> assertFalse(sentence.isBlank()));
    }

    private String sentenceFor(
            DebriefFallbackWriter.DebriefFacts base, SignalType type, String expectedSentence) {
        DebriefFallbackWriter.DebriefFacts withObservation = withObservations(base, List.of(
                new Observation(type, "Observation")));
        String text = writer.write(withObservation);
        assertTrue(text.contains(expectedSentence));
        return expectedSentence;
    }

    private DebriefFallbackWriter.DebriefFacts withLevel(
            DebriefFallbackWriter.DebriefFacts facts, String estimatedLevel, String difficulty) {
        return new DebriefFallbackWriter.DebriefFacts(
                facts.profileName(),
                difficulty,
                facts.mode(),
                facts.placement(),
                estimatedLevel,
                facts.nextPlacementLevel(),
                facts.scorePercent(),
                facts.correctAnswers(),
                facts.answeredQuestions(),
                facts.totalQuestions(),
                facts.timedOutQuestions(),
                facts.unansweredQuestions(),
                facts.averageSecondsPerQuestion(),
                facts.categories(),
                facts.skills(),
                facts.weakCategories(),
                facts.weakSkills(),
                facts.comparison(),
                facts.difficultyBreakdown(),
                facts.profileHistory(),
                facts.observations(),
                facts.simulationId());
    }

    private DebriefFallbackWriter.DebriefFacts withObservations(
            DebriefFallbackWriter.DebriefFacts facts,
            List<Observation> observations) {
        return new DebriefFallbackWriter.DebriefFacts(
                facts.profileName(),
                facts.difficulty(),
                facts.mode(),
                facts.placement(),
                facts.estimatedLevel(),
                facts.nextPlacementLevel(),
                facts.scorePercent(),
                facts.correctAnswers(),
                facts.answeredQuestions(),
                facts.totalQuestions(),
                facts.timedOutQuestions(),
                facts.unansweredQuestions(),
                facts.averageSecondsPerQuestion(),
                facts.categories(),
                facts.skills(),
                facts.weakCategories(),
                facts.weakSkills(),
                facts.comparison(),
                facts.difficultyBreakdown(),
                facts.profileHistory(),
                observations,
                facts.simulationId());
    }

    @Test
    void fallbackStartsWithExpectedOpeningForEachVerdict() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        assertTrue(writer.write(facts(25, 1, 4, categories, categories)).startsWith(NO_HIRE_OPENING));
        assertTrue(writer.write(facts(58, 7, 12, categories, categories)).startsWith(NOT_YET_OPENING));
        assertTrue(writer.write(facts(70, 3, 4, categories, categories)).startsWith(HIRE_WITH_RESERVE_OPENING));
        assertTrue(writer.write(facts(100, 4, 4, categories, List.of())).startsWith(HIRE_OPENING));
    }

    @Test
    void profileHistoryChangesOpeningForTheSameSimulation() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));
        DebriefFallbackWriter.DebriefFacts base = facts(58, 7, 12, categories, categories);

        String withTwoPrevious = writer.write(withHistory(base, new DebriefFallbackWriter.ProfileHistory(
                2, "simulation", "Junior", 50)));
        String withThreePrevious = writer.write(withHistory(base, new DebriefFallbackWriter.ProfileHistory(
                3, "simulation", "Junior", 50)));

        assertTrue(withTwoPrevious.startsWith("Je tranche : pas encore."));
        assertTrue(withThreePrevious.startsWith("Ce n'est pas encore ça :"));
    }

    @Test
    void explainsLevelWithQuestionDifficultyWhenScoreIsHighButLevelRemainsJunior() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));
        DebriefFallbackWriter.DebriefFacts base = facts(67, 4, 6, categories, List.of());
        DebriefFallbackWriter.DebriefFacts withBreakdown = new DebriefFallbackWriter.DebriefFacts(
                base.profileName(),
                base.difficulty(),
                base.mode(),
                base.placement(),
                base.estimatedLevel(),
                base.nextPlacementLevel(),
                base.scorePercent(),
                base.correctAnswers(),
                base.answeredQuestions(),
                base.totalQuestions(),
                base.timedOutQuestions(),
                base.unansweredQuestions(),
                base.averageSecondsPerQuestion(),
                base.categories(),
                base.skills(),
                base.weakCategories(),
                base.weakSkills(),
                base.comparison(),
                List.of(
                        new DebriefFallbackWriter.DifficultyBreakdown("Junior", 3, 3),
                        new DebriefFallbackWriter.DifficultyBreakdown("Intermédiaire", 1, 3)),
                base.profileHistory(),
                List.of(),
                base.simulationId());

        String text = writer.write(withBreakdown);

        assertTrue(text.contains(
                "Tes bonnes réponses viennent surtout des questions Junior : c'est pour ça que le niveau estimé reste Junior."));
    }

    private DebriefFallbackWriter.DebriefFacts facts(
            int scorePercent,
            int correct,
            int total,
            List<CompetencyResult> categories,
            List<CompetencyResult> weakCategories) {
        return new DebriefFallbackWriter.DebriefFacts(
                "Développeur",
                "Junior",
                "QCM",
                false,
                "Junior",
                null,
                scorePercent,
                correct,
                total,
                total,
                0,
                0,
                10,
                categories,
                List.of(),
                weakCategories,
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                SIMULATION_ID);
    }

    private DebriefFallbackWriter.DebriefFacts placementFacts(
            int scorePercent,
            int correct,
            int total,
            List<CompetencyResult> categories,
            List<CompetencyResult> weakCategories,
            String nextPlacementLevel) {
        return new DebriefFallbackWriter.DebriefFacts(
                "Développeur",
                "Junior",
                "QCM",
                true,
                "Junior",
                nextPlacementLevel,
                scorePercent,
                correct,
                total,
                total,
                0,
                0,
                10,
                categories,
                List.of(),
                weakCategories,
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                SIMULATION_ID);
    }

    private DebriefFallbackWriter.DebriefFacts withComparison(
            DebriefFallbackWriter.DebriefFacts facts,
            int previousScorePercent) {
        return new DebriefFallbackWriter.DebriefFacts(
                facts.profileName(),
                facts.difficulty(),
                facts.mode(),
                facts.placement(),
                facts.estimatedLevel(),
                facts.nextPlacementLevel(),
                facts.scorePercent(),
                facts.correctAnswers(),
                facts.answeredQuestions(),
                facts.totalQuestions(),
                facts.timedOutQuestions(),
                facts.unansweredQuestions(),
                facts.averageSecondsPerQuestion(),
                facts.categories(),
                facts.skills(),
                facts.weakCategories(),
                facts.weakSkills(),
                new DebriefFallbackWriter.Comparison(previousScorePercent, List.of()),
                facts.difficultyBreakdown(),
                facts.profileHistory(),
                facts.observations(),
                facts.simulationId());
    }

    private DebriefFallbackWriter.DebriefFacts withHistory(
            DebriefFallbackWriter.DebriefFacts facts,
            DebriefFallbackWriter.ProfileHistory history) {
        return new DebriefFallbackWriter.DebriefFacts(
                facts.profileName(),
                facts.difficulty(),
                facts.mode(),
                facts.placement(),
                facts.estimatedLevel(),
                facts.nextPlacementLevel(),
                facts.scorePercent(),
                facts.correctAnswers(),
                facts.answeredQuestions(),
                facts.totalQuestions(),
                facts.timedOutQuestions(),
                facts.unansweredQuestions(),
                facts.averageSecondsPerQuestion(),
                facts.categories(),
                facts.skills(),
                facts.weakCategories(),
                facts.weakSkills(),
                facts.comparison(),
                facts.difficultyBreakdown(),
                history,
                facts.observations(),
                facts.simulationId());
    }
}
