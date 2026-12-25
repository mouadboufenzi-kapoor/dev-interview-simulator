package com.interview.simulator.assistant.chat;

import java.util.ArrayList;
import java.util.List;

public final class ChatChainParser {

    private static final String OLLAMA = "ollama";
    private static final String GROQ = "groq";
    private static final String GEMINI = "gemini";
    private static final char SEPARATOR = ':';
    private static final String LIST_SEPARATOR = ",";

    private ChatChainParser() {
    }

    public static List<ChatChainStepSpec> parse(String chain, List<String> groqApiKeys, String geminiApiKey) {
        if (chain == null || chain.isBlank()) {
            throw new IllegalStateException(
                    "ASSISTANT_CHAT_CHAIN est vide : indique au moins une étape (ollama par défaut).");
        }
        List<ChatChainStepSpec> steps = new ArrayList<>();
        for (String raw : chain.split(LIST_SEPARATOR, -1)) {
            String token = raw.trim();
            if (token.isEmpty()) {
                throw new IllegalStateException("Étape vide dans ASSISTANT_CHAT_CHAIN : " + chain + ".");
            }
            steps.add(parseStep(token, groqApiKeys, geminiApiKey));
        }
        return List.copyOf(steps);
    }

    private static ChatChainStepSpec parseStep(String token, List<String> groqApiKeys, String geminiApiKey) {
        int separator = token.indexOf(SEPARATOR);
        String providerKey = separator < 0 ? token : token.substring(0, separator);
        String model = separator < 0 ? null : token.substring(separator + 1).trim();
        if (OLLAMA.equals(providerKey)) {
            if (separator >= 0) {
                throw malformed(token);
            }
            return new ChatChainStepSpec(ChatProvider.OLLAMA, null);
        }
        if (GROQ.equals(providerKey)) {
            requireModel(model, token);
            requireGroqKey(groqApiKeys, token);
            return new ChatChainStepSpec(ChatProvider.GROQ, model);
        }
        if (GEMINI.equals(providerKey)) {
            requireModel(model, token);
            requireKey(geminiApiKey, token, "GEMINI_API_KEY");
            return new ChatChainStepSpec(ChatProvider.GEMINI, model);
        }
        throw new IllegalStateException("Étape inconnue dans ASSISTANT_CHAT_CHAIN : " + token
                + ". Étapes possibles : groq:<modèle>, gemini:<modèle>, ollama.");
    }

    private static void requireModel(String model, String token) {
        if (model == null || model.isEmpty()) {
            throw malformed(token);
        }
    }

    private static void requireKey(String apiKey, String token, String envName) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Clé API manquante pour l'étape " + token
                    + " : définis la variable " + envName + ".");
        }
    }

    private static void requireGroqKey(List<String> apiKeys, String token) {
        boolean present = apiKeys != null
                && apiKeys.stream().anyMatch(key -> key != null && !key.isBlank());
        if (!present) {
            throw new IllegalStateException("Clé API manquante pour l'étape " + token
                    + " : définis GROQ_API_KEY_1 à GROQ_API_KEY_9 (ou GROQ_API_KEY).");
        }
    }

    private static IllegalStateException malformed(String token) {
        return new IllegalStateException("Étape mal écrite dans ASSISTANT_CHAT_CHAIN : " + token
                + ". Formats attendus : groq:<modèle>, gemini:<modèle>, ollama.");
    }
}
