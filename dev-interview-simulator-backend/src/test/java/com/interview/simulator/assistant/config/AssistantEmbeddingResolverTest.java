package com.interview.simulator.assistant.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantEmbeddingResolverTest {

    private static final String OLLAMA_MODEL = "bge-m3-cpu";
    private static final String GEMINI_MODEL = "gemini-embedding-001";

    @Test
    void ollamaIsDefaultAndNeedsNoKey() {
        AssistantEmbeddingResolver.Selection selection =
                AssistantEmbeddingResolver.resolve(null, "", OLLAMA_MODEL, GEMINI_MODEL);

        assertEquals("ollama", selection.provider());
        assertEquals(OLLAMA_MODEL, selection.model());
    }

    @Test
    void geminiWithKeyUsesGeminiModel() {
        AssistantEmbeddingResolver.Selection selection =
                AssistantEmbeddingResolver.resolve("gemini", "gemini-key", OLLAMA_MODEL, GEMINI_MODEL);

        assertEquals("gemini", selection.provider());
        assertEquals(GEMINI_MODEL, selection.model());
    }

    @Test
    void geminiWithoutKeyFailsWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> AssistantEmbeddingResolver.resolve("gemini", "  ", OLLAMA_MODEL, GEMINI_MODEL));

        assertTrue(exception.getMessage().contains("GEMINI_API_KEY"));
    }

    @Test
    void unknownProviderFailsWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> AssistantEmbeddingResolver.resolve("openai", "key", OLLAMA_MODEL, GEMINI_MODEL));

        assertTrue(exception.getMessage().contains("Fournisseur d'embedding inconnu"));
    }
}
