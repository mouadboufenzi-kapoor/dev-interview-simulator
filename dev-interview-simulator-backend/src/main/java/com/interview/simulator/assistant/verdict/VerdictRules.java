package com.interview.simulator.assistant.verdict;

import com.interview.simulator.user.dto.UserStatsResponse;
import com.interview.simulator.user.dto.UserStatsResponse.StatEntry;
import com.interview.simulator.user.dto.UserStatsResponse.WeakPointEntry;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class VerdictRules {

    static final int REJECTED_BELOW = 50;
    static final int HIRED_FROM = 75;
    static final int MIN_ANSWERS_TO_HIRE = 10;
    static final int MIN_STRONG_ANSWERS = 3;
    static final int MIN_STRONG_RATE = 60;
    static final int MAX_WEAK_RATE = 70;

    private VerdictRules() {
    }

    public static VerdictStamp stamp(VerdictFacts facts) {
        if (facts.completedSimulations() == 0 || facts.successRate() == null) {
            return VerdictStamp.NEW;
        }
        int rate = facts.successRate();
        if (rate < REJECTED_BELOW) {
            return VerdictStamp.REJECTED;
        }
        if (rate < HIRED_FROM || facts.totalAnswers() < MIN_ANSWERS_TO_HIRE) {
            return VerdictStamp.ON_THE_FENCE;
        }
        return VerdictStamp.HIRED;
    }

    public static VerdictFacts facts(UserStatsResponse stats, String profileName, String currentLevel) {
        Double rate = stats.recentSuccessRate() != null ? stats.recentSuccessRate() : stats.globalSuccessRate();
        Optional<StatEntry> strong = strongest(stats.byCategory());
        Optional<WeakPointEntry> weak = weakest(stats.weakPoints(), strong.map(StatEntry::name).orElse(null));
        return new VerdictFacts(
                profileName,
                currentLevel,
                stats.completedSimulations(),
                stats.totalAnswers(),
                rate == null ? null : (int) Math.round(rate),
                stats.trend(),
                strong.map(StatEntry::name).orElse(null),
                strong.map(entry -> (int) Math.round(entry.successRate())).orElse(null),
                weak.map(WeakPointEntry::name).orElse(null),
                weak.map(entry -> (int) Math.round(entry.successRate())).orElse(null));
    }

    public static String signature(Long profileId, VerdictFacts facts) {
        return profileId + ":" + facts.completedSimulations() + ":" + facts.totalAnswers();
    }

    private static Optional<StatEntry> strongest(List<StatEntry> categories) {
        if (categories == null) {
            return Optional.empty();
        }
        return categories.stream()
                .filter(entry -> entry.answered() >= MIN_STRONG_ANSWERS && entry.successRate() >= MIN_STRONG_RATE)
                .max(Comparator.comparingDouble(StatEntry::successRate).thenComparingInt(StatEntry::answered));
    }

    private static Optional<WeakPointEntry> weakest(List<WeakPointEntry> weakPoints, String strongName) {
        if (weakPoints == null) {
            return Optional.empty();
        }
        return weakPoints.stream()
                .filter(entry -> entry.successRate() < MAX_WEAK_RATE)
                .filter(entry -> !entry.name().equalsIgnoreCase(strongName == null ? "" : strongName))
                .min(Comparator.comparingDouble(WeakPointEntry::successRate));
    }
}
