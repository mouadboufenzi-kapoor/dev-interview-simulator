package com.interview.simulator.user.entity;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_levels")
public class UserLevel {

    @EmbeddedId
    private UserLevelId id;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DifficultyLevel level;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public UserLevel() {
    }

    public UserLevel(UserLevelId id, DifficultyLevel level) {
        this.id = id;
        this.level = level;
    }

    @PrePersist
    protected void onCreate() {
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public UserLevelId getId() { return id; }
    public void setId(UserLevelId id) { this.id = id; }
    public DifficultyLevel getLevel() { return level; }
    public void setLevel(DifficultyLevel level) { this.level = level; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
