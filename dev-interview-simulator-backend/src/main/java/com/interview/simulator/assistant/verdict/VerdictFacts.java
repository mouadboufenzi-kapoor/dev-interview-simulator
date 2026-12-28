package com.interview.simulator.assistant.verdict;

public record VerdictFacts(
        String profileName,
        String currentLevel,
        long completedSimulations,
        long totalAnswers,
        Integer successRate,
        String trend,
        String strong,
        Integer strongRate,
        String weak,
        Integer weakRate) {
}
