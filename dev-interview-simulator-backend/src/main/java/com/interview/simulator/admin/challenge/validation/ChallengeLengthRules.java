package com.interview.simulator.admin.challenge.validation;

import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedOption;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

public final class ChallengeLengthRules {

    public record Limits(int contextMax, int questionMax, int optionMax, int explanationMax) {
    }

    private static final Limits JUNIOR = new Limits(35, 15, 12, 45);
    private static final Limits INTERMEDIATE = new Limits(45, 15, 15, 55);
    private static final Limits ADVANCED = new Limits(55, 18, 18, 70);
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final String TOO_LONG_PREFIX = "trop longue : ";
    private static final String OPTION_IDEA_RULE =
            "une option = une seule idée, sans justification dans l'option.";

    private ChallengeLengthRules() {
    }

    public static Limits limitsFor(DifficultyLevel difficulty) {
        return switch (difficulty) {
            case JUNIOR -> JUNIOR;
            case INTERMEDIATE -> INTERMEDIATE;
            case ADVANCED -> ADVANCED;
        };
    }

    public static int wordCount(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        return WHITESPACE.split(value.trim()).length;
    }

    public static String promptRule(DifficultyLevel difficulty) {
        Limits limits = limitsFor(difficulty);
        return "Limites de longueur en mots (SITUATIONAL_QCM, niveau " + difficulty.name() + ") : "
                + "mise en situation " + limits.contextMax() + " maximum ; "
                + "question " + limits.questionMax() + " maximum ; "
                + "chaque option " + limits.optionMax() + " maximum ; "
                + "explication " + limits.explanationMax() + " maximum. "
                + OPTION_IDEA_RULE
                + " Une question qui dépasse une limite est refusée.";
    }

    public static List<String> problems(ImportedQuestion question) {
        if (question == null || question.type() != ChallengeType.SITUATIONAL_QCM
                || question.difficulty() == null) {
            return List.of();
        }
        List<String> optionContents = question.options() == null
                ? List.of()
                : question.options().stream()
                        .sorted(Comparator.comparingInt(ImportedOption::displayOrder))
                        .map(ImportedOption::content)
                        .toList();
        return problems(question.type(), question.difficulty(), question.context(),
                question.question(), question.explanation(), optionContents);
    }

    public static List<String> problems(
            ChallengeType type,
            DifficultyLevel difficulty,
            String context,
            String question,
            String explanation,
            List<String> optionContents) {
        if (type != ChallengeType.SITUATIONAL_QCM || difficulty == null) {
            return List.of();
        }
        Limits limits = limitsFor(difficulty);
        List<String> problems = new ArrayList<>();
        addProblem(problems, "mise en situation", context, limits.contextMax());
        addProblem(problems, "question", question, limits.questionMax());
        if (optionContents != null) {
            for (int index = 0; index < optionContents.size(); index++) {
                addProblem(problems, "option " + (index + 1), optionContents.get(index), limits.optionMax());
            }
        }
        addProblem(problems, "explication", explanation, limits.explanationMax());
        return problems;
    }

    private static void addProblem(List<String> problems, String label, String value, int max) {
        int words = wordCount(value);
        if (words > max) {
            problems.add(TOO_LONG_PREFIX + label + " " + words + "/" + max + " mots");
        }
    }
}
