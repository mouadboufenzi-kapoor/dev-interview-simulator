package com.interview.simulator.assistant.chat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatChainParserTest {

    private static final String GROQ_KEY = "groq-test-key";
    private static final String GEMINI_KEY = "gemini-test-key";
    private static final List<String> GROQ_KEYS = List.of(GROQ_KEY);

    @Test
    void parsesValidChainInOrder() {
        List<ChatChainStepSpec> steps = ChatChainParser.parse(
                "groq:llama-3.1-8b-instant,groq:llama-3.3-70b-versatile,"
                        + "groq:meta-llama/llama-4-scout-17b-16e-instruct,"
                        + "gemini:gemini-2.5-flash,ollama",
                GROQ_KEYS, GEMINI_KEY);

        assertEquals(5, steps.size());
        assertEquals(ChatProvider.GROQ, steps.get(0).provider());
        assertEquals("llama-3.1-8b-instant", steps.get(0).model());
        assertEquals("groq:llama-3.1-8b-instant", steps.get(0).label());
        assertEquals("meta-llama/llama-4-scout-17b-16e-instruct", steps.get(2).model());
        assertEquals(ChatProvider.GEMINI, steps.get(3).provider());
        assertEquals("gemini:gemini-2.5-flash", steps.get(3).label());
        assertEquals(ChatProvider.OLLAMA, steps.get(4).provider());
        assertEquals("ollama", steps.get(4).label());
    }

    @Test
    void acceptsSeveralGroqKeys() {
        List<ChatChainStepSpec> steps = ChatChainParser.parse(
                "groq:llama-3.1-8b-instant",
                List.of("key-1", "key-2", "key-3", "key-4", "key-5"), GEMINI_KEY);

        assertEquals(1, steps.size());
        assertEquals(ChatProvider.GROQ, steps.get(0).provider());
    }

    @Test
    void parsesOllamaWithoutKeys() {
        List<ChatChainStepSpec> steps = ChatChainParser.parse("ollama", List.of(), "");

        assertEquals(1, steps.size());
        assertEquals(ChatProvider.OLLAMA, steps.get(0).provider());
    }

    @Test
    void unknownStepFailsWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("openai:gpt-4", GROQ_KEYS, GEMINI_KEY));

        assertTrue(exception.getMessage().contains("Étape inconnue"));
    }

    @Test
    void malformedStepsFailWithClearMessage() {
        assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("groq:", GROQ_KEYS, GEMINI_KEY));
        assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("ollama:qwen3", GROQ_KEYS, GEMINI_KEY));
        assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("", GROQ_KEYS, GEMINI_KEY));
        assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("ollama,", GROQ_KEYS, GEMINI_KEY));
    }

    @Test
    void missingGroqKeyFailsWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("groq:llama-3.1-8b-instant", List.of(), GEMINI_KEY));

        assertTrue(exception.getMessage().contains("GROQ_API_KEY"));
    }

    @Test
    void blankGroqKeysFailWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("groq:llama-3.1-8b-instant", List.of("  "), GEMINI_KEY));

        assertTrue(exception.getMessage().contains("GROQ_API_KEY"));
    }

    @Test
    void missingGeminiKeyFailsWithClearMessage() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ChatChainParser.parse("gemini:gemini-2.5-flash", GROQ_KEYS, "  "));

        assertTrue(exception.getMessage().contains("GEMINI_API_KEY"));
    }
}
