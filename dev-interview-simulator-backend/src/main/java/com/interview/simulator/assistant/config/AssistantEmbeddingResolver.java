package com.interview.simulator.assistant.config;

import java.util.Locale;

public final class AssistantEmbeddingResolver {

    private static final String OLLAMA = "ollama";
    private static final String GEMINI = "gemini";

    private AssistantEmbeddingResolver() {
    }

    public static Selection resolve(String provider, String geminiApiKey,
                                    String ollamaModel, String geminiModel) {
        String normalized = provider == null || provider.isBlank()
                ? OLLAMA
                : provider.trim().toLowerCase(Locale.ROOT);
        if (OLLAMA.equals(normalized)) {
            return new Selection(OLLAMA, ollamaModel);
        }
        if (GEMINI.equals(normalized)) {
            if (geminiApiKey == null || geminiApiKey.isBlank()) {
                throw new IllegalStateException(
                        "Clé API manquante pour l'embedding gemini : définis la variable GEMINI_API_KEY.");
            }
            return new Selection(GEMINI, geminiModel);
        }
        throw new IllegalStateException("Fournisseur d'embedding inconnu : " + provider
                + ". Valeurs possibles : ollama, gemini.");
    }

    public record Selection(String provider, String model) {
    }
}
