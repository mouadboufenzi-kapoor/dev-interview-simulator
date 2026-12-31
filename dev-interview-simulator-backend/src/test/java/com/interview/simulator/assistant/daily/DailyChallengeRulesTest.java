package com.interview.simulator.assistant.daily;

import com.interview.simulator.assistant.daily.DailyChallengeStore.CategoryStat;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyChallengeRulesTest {

    private static final LocalDate THURSDAY = LocalDate.of(2027, 1, 7);

    @Test
    void theWeakestReliableCategoryComesFirst() {
        List<CategoryStat> targets = DailyChallengeRules.targets(List.of(
                new CategoryStat(1L, "Docker", 4, 3),
                new CategoryStat(2L, "Java", 9, 1),
                new CategoryStat(3L, "Git", 2, 0)));

        assertEquals(List.of(2L, 1L, 3L), targets.stream().map(CategoryStat::id).toList());
    }

    @Test
    void aTieIsBrokenByMoreAnswersThenByName() {
        List<CategoryStat> targets = DailyChallengeRules.targets(List.of(
                new CategoryStat(1L, "Spring Boot", 4, 2),
                new CategoryStat(2L, "API / Backend", 4, 2),
                new CategoryStat(3L, "Java", 8, 4)));

        assertEquals(List.of(3L, 2L, 1L), targets.stream().map(CategoryStat::id).toList());
    }

    @Test
    void perfectCategoriesAreNeverTargets() {
        assertTrue(DailyChallengeRules.targets(List.of(new CategoryStat(1L, "Java", 5, 5))).isEmpty());
    }

    @Test
    void theReasonWithoutTargetDependsOnHistory() {
        assertEquals(DailyChallengeReason.DISCOVERY, DailyChallengeRules.reasonWithoutTarget(List.of()));
        assertEquals(DailyChallengeReason.MASTERED,
                DailyChallengeRules.reasonWithoutTarget(List.of(new CategoryStat(1L, "Java", 5, 5))));
        assertEquals(DailyChallengeReason.RANDOM,
                DailyChallengeRules.reasonWithoutTarget(List.of(new CategoryStat(1L, "Java", 5, 2))));
    }

    @Test
    void theStreakKeepsYesterdayAliveUntilTodayIsPlayed() {
        List<LocalDate> days = List.of(THURSDAY.minusDays(1), THURSDAY.minusDays(2), THURSDAY.minusDays(4));

        assertEquals(2, DailyChallengeRules.streak(days, THURSDAY));
        assertEquals(3, DailyChallengeRules.streak(List.of(THURSDAY, THURSDAY.minusDays(1), THURSDAY.minusDays(2)),
                THURSDAY));
        assertEquals(0, DailyChallengeRules.streak(List.of(THURSDAY.minusDays(2)), THURSDAY));
    }

    @Test
    void theWeekStartsOnMonday() {
        List<Boolean> week = DailyChallengeRules.week(List.of(THURSDAY, THURSDAY.minusDays(3), THURSDAY.minusDays(4)),
                THURSDAY);

        assertEquals(List.of(true, false, false, true, false, false, false), week);
        assertEquals(3, DailyChallengeRules.todayIndex(THURSDAY));
    }

    @Test
    void aMissedAnswerGivesTheFirstSentenceOfTheCorrectExplanation() {
        String line = DailyChallengeRules.line(0, false,
                "Sans equals() et hashCode(), la clé n'est jamais retrouvée. Le reste est faux.", null);

        assertTrue(line.startsWith("Raté. Sans equals() et hashCode(), la clé n'est jamais retrouvée."));
        assertTrue(!line.contains("Le reste est faux"));
    }

    @Test
    void aMissedAnswerWithoutExplanationStaysShort() {
        assertTrue(DailyChallengeRules.line(1, false, null, " ").startsWith("Raté. "));
    }

    @Test
    void aLongExplanationIsCutOnAWord() {
        String sentence = DailyChallengeRules.firstSentence("mot ".repeat(80));

        assertTrue(sentence.length() <= DailyChallengeRules.MAX_EXPLANATION_LENGTH);
        assertTrue(sentence.endsWith("…"));
    }
}
