package com.interview.simulator.profile.repository;

import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProfilePlacementPositionRepository
        extends JpaRepository<ProfilePlacementPosition, ProfilePlacementPositionId> {

    List<ProfilePlacementPosition> findByIdProfileIdOrderByIdDisplayOrderAsc(Long profileId);
}
