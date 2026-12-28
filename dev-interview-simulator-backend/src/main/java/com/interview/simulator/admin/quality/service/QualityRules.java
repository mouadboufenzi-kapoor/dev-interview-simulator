package com.interview.simulator.admin.quality.service;

import com.interview.simulator.admin.challenge.validation.ChallengeLengthRules;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class QualityRules {

    public static final String LONGEST_RIGHT = "LONGEST_RIGHT";
    public static final String MUCH_LONGER_RIGHT = "MUCH_LONGER_RIGHT";
    public static final String CARICATURE = "CARICATURE";
    public static final String TOO_EASY_REAL = "TOO_EASY_REAL";
    public static final String TOO_LONG = "TOO_LONG";
    public static final String SUSPICIOUS_HARD = "SUSPICIOUS_HARD";

    public static final List<String> ALL_REASONS =
            List.of(LONGEST_RIGHT, MUCH_LONGER_RIGHT, CARICATURE, TOO_EASY_REAL, TOO_LONG, SUSPICIOUS_HARD);

    static final int MIN_ANSWERS = 10;
    static final double MUCH_LONGER_RATIO = 1.3;
    static final double EASY_SUCCESS_RATE = 90.0;
    static final double HARD_SUCCESS_RATE = 15.0;
    static final int MIN_CARICATURES = 2;

    private static final Pattern CARICATURE_WORDS = Pattern.compile(
            "\\b(jamais|toujours|ignorer|ignore|supprimer|supprime|désactiver|désactive|aucun|aucune|rien"
                    + "|au hasard|redémarrer|redémarre|attendre que|laisser tomber|ne rien)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private QualityRules() {
    }

    public record Option(String content, boolean correct) {
    }

    public record Question(
            ChallengeType type,
            DifficultyLevel difficulty,
            String context,
            String question,
            String explanation,
            List<Option> options,
            int answers,
            int correctAnswers) {
    }

    public record Result(int score, List<String> reasons, Double successRate, boolean suspicious) {
    }

    public static Result evaluate(Question question) {
        List<String> reasons = new ArrayList<>();
        int score = 0;
        List<Option> options = question.options() == null ? List.of() : question.options();
        int rightLength = options.stream().filter(Option::correct).mapToInt(option -> length(option.content()))
                .max().orElse(0);
        int longestWrong = options.stream().filter(option -> !option.correct())
                .mapToInt(option -> length(option.content())).max().orElse(0);
        if (rightLength > 0 && longestWrong > 0 && rightLength > longestWrong) {
            reasons.add(LONGEST_RIGHT);
            score += 25;
            if (rightLength >= longestWrong * MUCH_LONGER_RATIO) {
                reasons.add(MUCH_LONGER_RIGHT);
                score += 15;
            }
        }
        long caricatures = options.stream()
                .filter(option -> !option.correct())
                .filter(option -> option.content() != null && CARICATURE_WORDS.matcher(option.content()).find())
                .count();
        if (caricatures >= MIN_CARICATURES) {
            reasons.add(CARICATURE);
            score += 20;
        }
        Double successRate = null;
        boolean suspicious = false;
        if (question.answers() >= MIN_ANSWERS) {
            successRate = Math.round(1000.0 * question.correctAnswers() / question.answers()) / 10.0;
            if (successRate >= EASY_SUCCESS_RATE) {
                reasons.add(TOO_EASY_REAL);
                score += 30;
            } else if (successRate <= HARD_SUCCESS_RATE) {
                reasons.add(SUSPICIOUS_HARD);
                suspicious = true;
            }
        }
        if (!ChallengeLengthRules.problems(question.type(), question.difficulty(), question.context(),
                question.question(), question.explanation(),
                options.stream().map(Option::content).toList()).isEmpty()) {
            reasons.add(TOO_LONG);
            score += 10;
        }
        return new Result(Math.min(score, 100), List.copyOf(reasons), successRate, suspicious);
    }

    private static int length(String value) {
        return value == null ? 0 : value.strip().length();
    }
}
