package com.interview.simulator.assistant.service;

import com.interview.simulator.simulation.dto.SimulationResultDTO.CompetencyResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebriefFallbackWriterTest {

    private static final String EXPECTED_DEBRIEF =
            "Tu tiens la route sur les bases, mais un recruteur sentirait vite tes limites : 58 % en Développeur Junior (7/12). "
                    + "Ton point faible, c'est Docker (1/4) : un recruteur te ferait travailler ça. "
                    + "Lance une simulation ciblée sur Docker.";

    private final DebriefFallbackWriter writer = new DebriefFallbackWriter();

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
    void lowScoreGivesFragileVerdict() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(1L, "Docker", 1, 4));

        String text = writer.write(facts(25, 1, 4, categories, categories));

        assertTrue(text.startsWith(
                "Devant un recruteur, là, tu passerais pour fragile : 25 % en Développeur Junior (1/4)."));
        assertTrue(text.contains("Ton point faible, c'est Docker (1/4)"));
        assertTrue(text.endsWith("Lance une simulation ciblée sur Docker."));
    }

    @Test
    void solidScoreGivesSolidVerdict() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 3, 4));

        String text = writer.write(facts(70, 3, 4, categories, List.of()));

        assertTrue(text.startsWith(
                "Franchement, c'est solide pour un Junior : 70 % en Développeur Junior (3/4)."));
    }

    @Test
    void perfectScoreGivesReadyVerdictAndConfirmationAction() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));

        String text = writer.write(facts(100, 4, 4, categories, List.of()));

        assertTrue(text.startsWith(
                "Là, tu serais crédible en entretien Junior : 100 % en Développeur Junior (4/4)."));
        assertTrue(text.contains("Aucun point faible"));
        assertTrue(text.endsWith("Enchaîne 2 ou 3 simulations pour confirmer que tu es prêt."));
    }

    @Test
    void fiftyPercentBelongsToEncouragingVerdict() {
        CompetencyResult docker = new CompetencyResult(1L, "Docker", 1, 2);

        String text = writer.write(facts(50, 1, 2, List.of(docker), List.of(docker)));

        assertTrue(text.startsWith("Tu tiens la route sur les bases"));
        assertTrue(text.contains("Ton point faible, c'est Docker (1/2)"));
        assertTrue(text.endsWith("Lance une simulation ciblée sur Docker."));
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

        assertTrue(text.contains("Continue le test en niveau Intermédiaire, en surveillant Docker."));
        assertFalse(text.contains("Lance une simulation ciblée"));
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
                base.profileHistory());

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
                null);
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
                null);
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
                facts.profileHistory());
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
                history);
    }
}
