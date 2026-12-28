package com.interview.simulator.assistant.verdict;

import com.interview.simulator.user.dto.UserStatsResponse;
import com.interview.simulator.user.dto.UserStatsResponse.StatEntry;
import com.interview.simulator.user.dto.UserStatsResponse.WeakPointEntry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VerdictRulesTest {

    static UserStatsResponse stats(long completed, long answers, Double recent, Double global,
                                   List<StatEntry> categories, List<WeakPointEntry> weak) {
        return new UserStatsResponse(completed, completed, answers, 0, global, recent, null, "UP", null, null,
                categories, List.of(), List.of(), List.of(), weak, null);
    }

    static VerdictFacts facts(long completed, long answers, Integer rate) {
        return new VerdictFacts("Développeur", "JUNIOR", completed, answers, rate, null, null, null, null, null);
    }

    @Test
    void stampFollowsTheSuccessRate() {
        assertEquals(VerdictStamp.NEW, VerdictRules.stamp(facts(0, 0, null)));
        assertEquals(VerdictStamp.REJECTED, VerdictRules.stamp(facts(3, 30, 42)));
        assertEquals(VerdictStamp.ON_THE_FENCE, VerdictRules.stamp(facts(3, 30, 62)));
        assertEquals(VerdictStamp.HIRED, VerdictRules.stamp(facts(3, 30, 80)));
    }

    @Test
    void tooFewAnswersCannotBeHired() {
        assertEquals(VerdictStamp.ON_THE_FENCE, VerdictRules.stamp(facts(1, 6, 100)));
    }

    @Test
    void factsPickRecentRateStrongestCategoryAndWeakestPoint() {
        UserStatsResponse stats = stats(4, 40, 65.4, 50.0,
                List.of(new StatEntry(1L, "Java", 10, 8, 80.0), new StatEntry(2L, "Git", 2, 2, 100.0),
                        new StatEntry(3L, "Spring", 10, 4, 40.0)),
                List.of(new WeakPointEntry(3L, "Spring", 10, 4, 40.0, "CATEGORY"),
                        new WeakPointEntry(4L, "Docker", 5, 1, 20.0, "CATEGORY")));

        VerdictFacts facts = VerdictRules.facts(stats, "Développeur", "JUNIOR");

        assertEquals(65, facts.successRate());
        assertEquals("Java", facts.strong());
        assertEquals("Docker", facts.weak());
        assertEquals(20, facts.weakRate());
    }

    @Test
    void noStrongPointWhenNothingIsGoodEnough() {
        UserStatsResponse stats = stats(1, 6, null, 30.0,
                List.of(new StatEntry(1L, "Java", 6, 2, 33.0)), List.of());

        VerdictFacts facts = VerdictRules.facts(stats, "Développeur", "JUNIOR");

        assertNull(facts.strong());
        assertNull(facts.weak());
        assertEquals(30, facts.successRate());
    }

    @Test
    void signatureChangesWithEachNewSimulation() {
        String before = VerdictRules.signature(7L, facts(2, 12, 60));
        String after = VerdictRules.signature(7L, facts(3, 18, 60));

        assertEquals("7:2:12", before);
        assertEquals("7:3:18", after);
    }
}
