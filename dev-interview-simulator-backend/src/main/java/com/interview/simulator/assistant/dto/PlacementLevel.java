package com.interview.simulator.assistant.dto;

public enum PlacementLevel {
    BEGINNER("Débutant"),
    JUNIOR("Junior"),
    JUNIOR_INTERMEDIATE("Junior – Intermédiaire"),
    INTERMEDIATE("Intermédiaire"),
    SENIOR("Senior"),
    ADVANCED_TO_CONFIRM("Avancé à confirmer");

    private final String label;

    PlacementLevel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
