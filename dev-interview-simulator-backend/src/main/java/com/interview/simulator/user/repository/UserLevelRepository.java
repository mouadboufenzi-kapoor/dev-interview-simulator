package com.interview.simulator.user.repository;

import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserLevelRepository extends JpaRepository<UserLevel, UserLevelId> {
}
