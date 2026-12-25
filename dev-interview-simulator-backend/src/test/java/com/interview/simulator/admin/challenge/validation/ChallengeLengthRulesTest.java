package com.interview.simulator.admin.challenge.validation;

import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.entity.SelectionType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChallengeLengthRulesTest {

    @Test
    void limitsAreDefinedForEachDifficulty() {
        assertEquals(new ChallengeLengthRules.Limits(35, 15, 12, 45),
                ChallengeLengthRules.limitsFor(DifficultyLevel.JUNIOR));
        assertEquals(new ChallengeLengthRules.Limits(45, 15, 15, 55),
                ChallengeLengthRules.limitsFor(DifficultyLevel.INTERMEDIATE));
        assertEquals(new ChallengeLengthRules.Limits(55, 18, 18, 70),
                ChallengeLengthRules.limitsFor(DifficultyLevel.ADVANCED));
    }

    @Test
    void valueAtTheLimitIsAcceptedAndJustAboveIsRejected() {
        for (DifficultyLevel difficulty : DifficultyLevel.values()) {
            ChallengeLengthRules.Limits limits = ChallengeLengthRules.limitsFor(difficulty);
            String shortText = words(1);
            String shortOptions = words(1);

            assertTrue(ChallengeLengthRules.problems(ChallengeType.SITUATIONAL_QCM, difficulty,
                    words(limits.contextMax()), words(limits.questionMax()),
                    words(limits.explanationMax()),
                    List.of(words(limits.optionMax()), words(limits.optionMax()))).isEmpty());

            assertProblems(difficulty, words(limits.contextMax() + 1), shortText, shortText,
                    List.of(shortOptions),
                    "trop longue : mise en situation " + (limits.contextMax() + 1) + "/"
                            + limits.contextMax() + " mots");
            assertProblems(difficulty, shortText, words(limits.questionMax() + 1), shortText,
                    List.of(shortOptions),
                    "trop longue : question " + (limits.questionMax() + 1) + "/"
                            + limits.questionMax() + " mots");
            assertProblems(difficulty, shortText, shortText, shortText,
                    List.of(words(limits.optionMax() + 1), shortOptions),
                    "trop longue : option 1 " + (limits.optionMax() + 1) + "/"
                            + limits.optionMax() + " mots");
            assertProblems(difficulty, shortText, shortText, words(limits.explanationMax() + 1),
                    List.of(shortOptions),
                    "trop longue : explication " + (limits.explanationMax() + 1) + "/"
                            + limits.explanationMax() + " mots");
        }
    }

    @Test
    void nonQcmTypesAreIgnored() {
        for (ChallengeType type : ChallengeType.values()) {
            if (type == ChallengeType.SITUATIONAL_QCM) {
                continue;
            }
            assertTrue(ChallengeLengthRules.problems(type, DifficultyLevel.JUNIOR,
                    words(500), words(500), words(500),
                    List.of(words(500), words(500), words(500), words(500))).isEmpty());
            assertTrue(ChallengeLengthRules.problems(importedQuestion(type, words(500))).isEmpty());
        }
    }

    @Test
    void promptRuleContainsLimitsAndOptionRule() {
        String rule = ChallengeLengthRules.promptRule(DifficultyLevel.INTERMEDIATE);

        assertTrue(rule.contains("mise en situation 45 maximum"));
        assertTrue(rule.contains("question 15 maximum"));
        assertTrue(rule.contains("chaque option 15 maximum"));
        assertTrue(rule.contains("explication 55 maximum"));
        assertTrue(rule.contains("une option = une seule idée, sans justification dans l'option"));
    }

    private void assertProblems(
            DifficultyLevel difficulty,
            String context,
            String question,
            String explanation,
            List<String> options,
            String expected) {
        List<String> problems = ChallengeLengthRules.problems(
                ChallengeType.SITUATIONAL_QCM, difficulty, context, question, explanation, options);

        assertEquals(List.of(expected), problems);
    }

    private ImportedQuestion importedQuestion(ChallengeType type, String explanation) {
        return new ImportedQuestion(
                "ext-1",
                "Titre",
                type,
                DifficultyLevel.JUNIOR,
                SelectionType.SINGLE_CHOICE,
                words(500),
                words(500),
                null,
                null,
                explanation,
                null,
                null,
                90,
                10,
                Set.of("Java"),
                Set.of("Spring"),
                Set.of("DEVELOPER"),
                null,
                null,
                null,
                List.of());
    }

    private String words(int count) {
        return String.join(" ", java.util.Collections.nCopies(count, "mot"));
    }
}
