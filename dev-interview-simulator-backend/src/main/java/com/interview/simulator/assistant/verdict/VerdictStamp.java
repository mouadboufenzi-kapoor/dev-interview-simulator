package com.interview.simulator.assistant.verdict;

public enum VerdictStamp {
    NEW("NOUVEAU"),
    REJECTED("RECALÉ"),
    ON_THE_FENCE("EN BALANCE"),
    HIRED("RETENU");

    private final String label;

    VerdictStamp(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
