package com.interview.simulator.profile.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class ProfilePlacementPositionId implements Serializable {

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    public ProfilePlacementPositionId() {
    }

    public ProfilePlacementPositionId(Long profileId, Integer displayOrder) {
        this.profileId = profileId;
        this.displayOrder = displayOrder;
    }

    public Long getProfileId() { return profileId; }
    public void setProfileId(Long profileId) { this.profileId = profileId; }
    public Integer getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(Integer displayOrder) { this.displayOrder = displayOrder; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProfilePlacementPositionId that = (ProfilePlacementPositionId) o;
        return Objects.equals(profileId, that.profileId) && Objects.equals(displayOrder, that.displayOrder);
    }

    @Override
    public int hashCode() {
        return Objects.hash(profileId, displayOrder);
    }
}
