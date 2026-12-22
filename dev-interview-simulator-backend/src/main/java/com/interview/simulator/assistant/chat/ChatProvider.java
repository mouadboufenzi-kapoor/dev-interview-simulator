package com.interview.simulator.assistant.chat;

public enum ChatProvider {

    GROQ("groq"),
    GEMINI("gemini"),
    OLLAMA("ollama");

    private final String key;

    ChatProvider(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
