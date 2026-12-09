package com.interview.simulator.profile.entity;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "profile_placement_positions")
public class ProfilePlacementPosition {

    @EmbeddedId
    private ProfilePlacementPositionId id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DifficultyLevel difficulty;

    @Enumerated(EnumType.STRING)
    @Column(name = "challenge_type", nullable = false, length = 30)
    private ChallengeType challengeType;

    @Column(nullable = false, length = 120)
    private String categories;

    public ProfilePlacementPosition() {
    }

    public ProfilePlacementPosition(ProfilePlacementPositionId id, DifficultyLevel difficulty,
                                    ChallengeType challengeType, String categories) {
        this.id = id;
        this.difficulty = difficulty;
        this.challengeType = challengeType;
        this.categories = categories;
    }

    public ProfilePlacementPositionId getId() { return id; }
    public void setId(ProfilePlacementPositionId id) { this.id = id; }
    public DifficultyLevel getDifficulty() { return difficulty; }
    public void setDifficulty(DifficultyLevel difficulty) { this.difficulty = difficulty; }
    public ChallengeType getChallengeType() { return challengeType; }
    public void setChallengeType(ChallengeType challengeType) { this.challengeType = challengeType; }
    public String getCategories() { return categories; }
    public void setCategories(String categories) { this.categories = categories; }
}
