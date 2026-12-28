package com.interview.simulator.admin.quality.service;

import com.interview.simulator.admin.quality.service.QualityRules.Option;
import com.interview.simulator.admin.quality.service.QualityRules.Question;
import com.interview.simulator.admin.quality.service.QualityRules.Result;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityRulesTest {

    private static Question question(List<Option> options, int answers, int correct) {
        return new Question(ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR,
                "Un conteneur redémarre en boucle.", "Que fais-tu en premier ?", "Les logs montrent la cause.",
                options, answers, correct);
    }

    @Test
    void longestAndMuchLongerRightAnswerIsFlagged() {
        Result result = QualityRules.evaluate(question(List.of(
                new Option("Lire les logs du conteneur pour trouver la cause du crash", true),
                new Option("Changer de port", false),
                new Option("Mettre à jour Docker", false)), 0, 0));

        assertEquals(List.of(QualityRules.LONGEST_RIGHT, QualityRules.MUCH_LONGER_RIGHT), result.reasons());
        assertEquals(40, result.score());
        assertNull(result.successRate());
    }

    @Test
    void balancedOptionsAreNotFlagged() {
        Result result = QualityRules.evaluate(question(List.of(
                new Option("Lire les logs", true),
                new Option("Changer le port", false),
                new Option("Vider le cache", false)), 0, 0));

        assertTrue(result.reasons().isEmpty());
        assertEquals(0, result.score());
    }

    @Test
    void caricaturalWrongAnswersAreFlagged() {
        Result result = QualityRules.evaluate(question(List.of(
                new Option("Lire les logs", true),
                new Option("Ignorer le problème", false),
                new Option("Ne jamais toucher au conteneur", false),
                new Option("Vider le cache", false)), 0, 0));

        assertTrue(result.reasons().contains(QualityRules.CARICATURE));
    }

    @Test
    void realSuccessRateMarksTooEasyOrSuspiciousQuestions() {
        List<Option> options = List.of(new Option("Lire", true), new Option("Port", false));

        Result easy = QualityRules.evaluate(question(options, 20, 19));
        Result suspicious = QualityRules.evaluate(question(options, 20, 2));
        Result tooFew = QualityRules.evaluate(question(options, 9, 9));

        assertTrue(easy.reasons().contains(QualityRules.TOO_EASY_REAL));
        assertEquals(95.0, easy.successRate());
        assertTrue(suspicious.suspicious());
        assertTrue(suspicious.reasons().contains(QualityRules.SUSPICIOUS_HARD));
        assertFalse(tooFew.reasons().contains(QualityRules.TOO_EASY_REAL));
        assertNull(tooFew.successRate());
    }

    @Test
    void scoreIsCappedAtOneHundred() {
        String longContext = "mot ".repeat(200);
        Result result = QualityRules.evaluate(new Question(ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR,
                longContext, "Que fais-tu ?", "Explication.", List.of(
                        new Option("Lire les logs du conteneur pour trouver la cause du crash", true),
                        new Option("Ignorer", false),
                        new Option("Ne rien faire", false)), 30, 30));

        assertEquals(100, result.score());
        assertTrue(result.reasons().contains(QualityRules.TOO_LONG));
    }
}
