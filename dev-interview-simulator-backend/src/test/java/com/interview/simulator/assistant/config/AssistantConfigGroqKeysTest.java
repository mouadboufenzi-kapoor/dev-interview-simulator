package com.interview.simulator.assistant.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantConfigGroqKeysTest {

    @Test
    void keepsTrimmedUniqueKeysInOrder() {
        List<String> keys = AssistantConfig.groqApiKeys(
                List.of(" key-1 ", "", "  ", "key-2", "key-1", "key-3"));

        assertEquals(List.of("key-1", "key-2", "key-3"), keys);
    }

    @Test
    void handlesMissingOrBlankKeys() {
        assertTrue(AssistantConfig.groqApiKeys(null).isEmpty());
        assertTrue(AssistantConfig.groqApiKeys(List.of()).isEmpty());
        assertTrue(AssistantConfig.groqApiKeys(List.of(" ", "")).isEmpty());
    }
}
