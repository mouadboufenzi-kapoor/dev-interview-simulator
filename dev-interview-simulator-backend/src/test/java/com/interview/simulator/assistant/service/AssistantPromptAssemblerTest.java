package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.rag.KnowledgeHit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantPromptAssemblerTest {

    private final AssistantPromptAssembler assembler = new AssistantPromptAssembler();

    @Test
    void emptyContextIsExplicit() {
        String prompt = assembler.assemble("Règles de l'assistant.", List.of());

        assertEquals("Règles de l'assistant.\n\n<contexte>\n" + AssistantPromptAssembler.EMPTY_CONTEXT
                + "\n</contexte>", prompt);
        assertFalse(prompt.contains("["));
    }

    @Test
    void hitsArePrefixedWithDocIdAndSection() {
        List<KnowledgeHit> hits = List.of(
                new KnowledgeHit("niveaux", "Les niveaux", "Trois niveaux existent."),
                new KnowledgeHit("faq", "Questions", "Réponses fréquentes."));

        String prompt = assembler.assemble("Règles de l'assistant.", hits);

        assertEquals("Règles de l'assistant.\n\n<contexte>\n"
                + "[niveaux › Les niveaux]\nTrois niveaux existent.\n\n"
                + "[faq › Questions]\nRéponses fréquentes.\n</contexte>", prompt);
        assertTrue(prompt.startsWith("Règles de l'assistant.\n\n<contexte>"));
        assertTrue(prompt.endsWith("</contexte>"));
    }
}
