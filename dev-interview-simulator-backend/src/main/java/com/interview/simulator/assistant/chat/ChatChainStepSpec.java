package com.interview.simulator.assistant.chat;

public record ChatChainStepSpec(ChatProvider provider, String model) {

    public String label() {
        return model == null ? provider.key() : provider.key() + ":" + model;
    }
}
