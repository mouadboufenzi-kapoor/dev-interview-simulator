package com.interview.simulator.assistant.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AssistantReplyGuardTest {

    private final AssistantReplyGuard guard = new AssistantReplyGuard();

    @Test
    void removesThinkBlock() {
        AssistantReplyGuard.GuardedReply reply =
                guard.clean("<think>internal reasoning</think>\nVoici la réponse.");

        assertEquals("Voici la réponse.", reply.text());
        assertEquals(AssistantReplyGuard.GuardStatus.PASSED, reply.status());
    }

    @Test
    void replacesCodeBlockWithStandardRefusal() {
        AssistantReplyGuard.GuardedReply reply =
                guard.clean("Voici un exemple :\n```python\ndef trier(liste):\n    return sorted(liste)\n```");

        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, reply.text());
        assertEquals(AssistantReplyGuard.GuardStatus.CODE, reply.status());
    }

    @Test
    void removesBoldAndHeadingsAndBullets() {
        AssistantReplyGuard.GuardedReply reply =
                guard.clean("## Fonctionnalités\n- **Gratuit** : le test est __rapide__.\n* Utilise `React`.");

        assertEquals("Fonctionnalités\nGratuit : le test est rapide.\nUtilise React.", reply.text());
    }

    @Test
    void keepsNormalTextUnchanged() {
        AssistantReplyGuard.GuardedReply reply =
                guard.clean("InterviewLab propose six profils pour t'entraîner.");

        assertEquals("InterviewLab propose six profils pour t'entraîner.", reply.text());
        assertEquals(AssistantReplyGuard.GuardStatus.PASSED, reply.status());
    }

    @Test
    void replacesEnglishReplyWithFrenchOnlyRefusal() {
        AssistantReplyGuard.GuardedReply reply =
                guard.clean("The assistant is not available right now. Please try again later.");

        assertEquals(AssistantReplyGuard.FRENCH_ONLY_REFUSAL, reply.text());
        assertEquals(AssistantReplyGuard.GuardStatus.LANGUAGE, reply.status());
    }

    @Test
    void keepsFrenchReplyWithTechnicalEnglishWords() {
        String original = "InterviewLab propose six profils avec Spring Boot, Docker et React pour t'entraîner.";

        assertEquals(original, guard.clean(original).text());
    }
}
