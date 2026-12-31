package com.interview.simulator.assistant.daily;

import java.util.List;

public record DailyChallengeResponse(
        String state,
        Long dailyChallengeId,
        String reason,
        Long profileId,
        Long categoryId,
        String categoryName,
        String difficulty,
        int streak,
        List<Boolean> week,
        int todayIndex,
        Question question,
        Result result
) {

    public static final String QUESTION = "QUESTION";
    public static final String ANSWERED = "ANSWERED";
    public static final String EMPTY = "EMPTY";

    public record Question(
            String context,
            String question,
            String codeSnippet,
            String codeLanguage,
            List<Option> options
    ) {}

    public record Option(Long id, String content) {}

    public record Result(
            Long selectedOptionId,
            Long correctOptionId,
            boolean correct,
            String laboboLine
    ) {}
}
