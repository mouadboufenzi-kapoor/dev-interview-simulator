package com.interview.simulator.assistant.debrief;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "simulation_debrief")
public class SimulationDebrief {

    @Id
    @Column(name = "simulation_id")
    private Long simulationId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(length = 80)
    private String provider;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public SimulationDebrief() {
    }

    public SimulationDebrief(Long simulationId, String content, String provider) {
        this.simulationId = simulationId;
        this.content = content;
        this.provider = provider;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getSimulationId() {
        return simulationId;
    }

    public String getContent() {
        return content;
    }

    public String getProvider() {
        return provider;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
