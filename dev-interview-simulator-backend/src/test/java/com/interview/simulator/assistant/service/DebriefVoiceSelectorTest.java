package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefFallbackWriter.HireVerdict;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Tone;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Voice;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DebriefVoiceSelectorTest {

    private final DebriefVoiceSelector selector = new DebriefVoiceSelector();

    @Test
    void consecutiveSimulationsWithoutProfileHistoryUseDifferentVoices() {
        assertNotEquals(selector.select(41L, null), selector.select(42L, null));
    }

    @Test
    void sameSimulationKeepsTheSameVoice() {
        assertEquals(selector.select(42L, null), selector.select(42L, null));
        assertEquals(selector.select(42L, 5L), selector.select(42L, 5L));
    }

    @Test
    void profileHistoryCountsTwoAndThreeGiveDifferentVoicesWhateverSimulationId() {
        for (long firstId = 0; firstId < 4; firstId++) {
            for (long secondId = 0; secondId < 4; secondId++) {
                assertNotEquals(selector.select(firstId, 2L), selector.select(secondId, 3L));
            }
        }
        assertEquals(Voice.TRANCHE, selector.select(100L, 2L));
        assertEquals(Voice.CASH, selector.select(200L, 3L));
    }

    @Test
    void toneMatchesHireVerdict() {
        assertEquals(Tone.SEVERE, selector.toneFor(HireVerdict.NO_HIRE));
        assertEquals(Tone.FERME, selector.toneFor(HireVerdict.NOT_YET));
        assertEquals(Tone.MITIGE, selector.toneFor(HireVerdict.HALFWAY));
        assertEquals(Tone.EXIGEANT, selector.toneFor(HireVerdict.HIRE_WITH_RESERVE));
        assertEquals(Tone.RESPECT_DEFI, selector.toneFor(HireVerdict.HIRE));
    }
}
