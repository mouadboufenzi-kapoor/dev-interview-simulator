package com.interview.simulator.assistant.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "guest_assistant_usage")
public class GuestAssistantUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 16)
    private String kind;

    @Column(name = "guest_id_hash", length = 64)
    private String guestIdHash;

    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    @Column(name = "simulation_id")
    private Long simulationId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public GuestAssistantUsage() {
    }

    public GuestAssistantUsage(
            String kind,
            String guestIdHash,
            String ipHash,
            Long simulationId,
            Long userId) {
        this.kind = kind;
        this.guestIdHash = guestIdHash;
        this.ipHash = ipHash;
        this.simulationId = simulationId;
        this.userId = userId;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getKind() {
        return kind;
    }

    public String getGuestIdHash() {
        return guestIdHash;
    }

    public String getIpHash() {
        return ipHash;
    }

    public Long getSimulationId() {
        return simulationId;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
