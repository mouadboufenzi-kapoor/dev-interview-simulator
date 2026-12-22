package com.interview.simulator.assistant.rag;

public record EmbeddingDescriptor(String provider, String model) {

    public String label() {
        return provider + ":" + model;
    }
}
