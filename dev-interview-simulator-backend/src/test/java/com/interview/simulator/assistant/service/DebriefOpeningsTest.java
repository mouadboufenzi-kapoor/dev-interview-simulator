package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefVoiceSelector.Tone;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Voice;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebriefOpeningsTest {

    private static final List<String> FORBIDDEN_PHRASES = List.of(
            "change de métier",
            "abandonne",
            "laisse tomber",
            "nul",
            "inutile");

    private final DebriefOpenings openings = new DebriefOpenings();

    @Test
    void eachVoiceAndToneHasAtLeastThreeOpenings() {
        for (Voice voice : Voice.values()) {
            for (Tone tone : Tone.values()) {
                List<String> candidates = openings.openings(voice, tone);
                assertTrue(candidates.size() >= 3);
                candidates.forEach(candidate -> assertFalse(candidate.isBlank()));
            }
        }
    }

    @Test
    void openingsAreUniqueAcrossTheWholeBank() {
        List<String> all = new ArrayList<>();
        for (Voice voice : Voice.values()) {
            for (Tone tone : Tone.values()) {
                all.addAll(openings.openings(voice, tone));
            }
        }
        Set<String> unique = new HashSet<>(all);

        assertEquals(all.size(), unique.size());
    }

    @Test
    void openingsNeverContainForbiddenPhrases() {
        for (Voice voice : Voice.values()) {
            for (Tone tone : Tone.values()) {
                for (String candidate : openings.openings(voice, tone)) {
                    String normalized = candidate.toLowerCase(Locale.ROOT);
                    for (String forbidden : FORBIDDEN_PHRASES) {
                        assertFalse(normalized.contains(forbidden));
                    }
                }
            }
        }
    }

    @Test
    void openingChoiceDependsOnSimulationIdAndStaysStable() {
        String first = openings.opening(Voice.CASH, Tone.SEVERE, 0L);
        String second = openings.opening(Voice.CASH, Tone.SEVERE, 1L);

        assertNotEquals(first, second);
        assertEquals(first, openings.opening(Voice.CASH, Tone.SEVERE, 0L));
    }
}
